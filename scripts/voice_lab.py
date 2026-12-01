#!/usr/bin/env python3
"""Phase 0 voice test: compare speech-to-text engines on the Owner's own recordings.

1. Pulls voice-lab/ (WAV clips + Android's live results) from the phone with adb.
2. Sends each clip to every engine that has a key in secrets.env.
3. Writes voice-lab/report.md and prints a summary.

secrets.env (project root, git-ignored) may contain any of (engines without a key are skipped):
    GROQ_API_KEY=...
    OPENAI_API_KEY=...
    DEEPSEEK_API_KEY=...
    ELEVENLABS_API_KEY=...
    GEMINI_API_KEY=...

Transcripts are cached in voice-lab/transcripts.json, so re-running costs nothing.
Use --no-pull to skip adb, --redo ENGINE to re-run one engine.
"""
import argparse
import base64
import json
import re
import subprocess
import sys
import unicodedata
import urllib.error
import urllib.request
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LAB = ROOT / "voice-lab"
PHONE_DIR = "/sdcard/Android/data/app.saypurse/files/voice-lab"

ENGINES = {
    # name: (key var, url, model)
    "groq": ("GROQ_API_KEY", "https://api.groq.com/openai/v1/audio/transcriptions", "whisper-large-v3"),
    "openai": ("OPENAI_API_KEY", "https://api.openai.com/v1/audio/transcriptions", "gpt-4o-transcribe"),
    "deepseek": ("DEEPSEEK_API_KEY", "https://api.deepseek.com/v1/tools/asr", None),
    "elevenlabs": ("ELEVENLABS_API_KEY", "https://api.elevenlabs.io/v1/speech-to-text", "scribe_v1"),
    "gemini": ("GEMINI_API_KEY",
               "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent",
               None),
    # Flash-Lite has a much larger free daily quota than Flash, so test it too.
    "gemini-lite": ("GEMINI_API_KEY",
                    "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent",
                    None),
}

GEMINI_PROMPT = (
    "Transcribe this audio exactly as spoken. The speaker is from Bangladesh and talks about "
    "money in Bangla, English or a mix. Write Bangla in Bangla script and English words in "
    "English. Write amounts as digits. Reply with the transcript only."
)

BN_DIGITS = str.maketrans("০১২৩৪৫৬৭৮৯", "0123456789")


def load_secrets() -> dict:
    f = ROOT / "secrets.env"
    out = {}
    if f.exists():
        for line in f.read_text().splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip().strip('"').strip("'")
    return out


def pull():
    LAB.mkdir(exist_ok=True)
    adb = "/data/android/sdk/platform-tools/adb"
    r = subprocess.run([adb, "pull", f"{PHONE_DIR}/.", str(LAB)], capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit(f"adb pull failed: {r.stderr.strip() or r.stdout.strip()}")
    print(r.stdout.strip().splitlines()[-1] if r.stdout.strip() else "pulled")


def multipart(fields: dict, file_path: Path) -> tuple[bytes, str]:
    b = uuid.uuid4().hex
    parts = []
    for k, v in fields.items():
        parts.append(f'--{b}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode())
    parts.append(
        f'--{b}\r\nContent-Disposition: form-data; name="file"; filename="{file_path.name}"\r\n'
        f"Content-Type: audio/wav\r\n\r\n".encode()
        + file_path.read_bytes()
        + b"\r\n"
    )
    parts.append(f"--{b}--\r\n".encode())
    return b"".join(parts), f"multipart/form-data; boundary={b}"


def build_request(engine: str, key: str, wav: Path, lang: str) -> urllib.request.Request:
    _, url, model = ENGINES[engine]
    # Groq's Cloudflare front rejects Python's default User-Agent (error 1010).
    headers = {"User-Agent": "saypurse-voice-lab/0.1"}
    if engine.startswith("gemini"):
        headers |= {"x-goog-api-key": key, "Content-Type": "application/json"}
        body = json.dumps({"contents": [{"parts": [
            {"text": GEMINI_PROMPT},
            {"inline_data": {"mime_type": "audio/wav",
                             "data": base64.b64encode(wav.read_bytes()).decode()}},
        ]}]}).encode()
        return urllib.request.Request(url, data=body, method="POST", headers=headers)
    if engine == "elevenlabs":
        fields = {"model_id": model, "language_code": "ben" if lang.startswith("bn") else "eng"}
        headers["xi-api-key"] = key
    elif model:  # OpenAI-style (groq, openai)
        fields = {"model": model, "language": lang[:2], "response_format": "json"}
        headers["Authorization"] = f"Bearer {key}"
    else:  # deepseek asr: no options, language is auto-detected
        fields = {}
        headers["Authorization"] = f"Bearer {key}"
    body, headers["Content-Type"] = multipart(fields, wav)
    return urllib.request.Request(url, data=body, method="POST", headers=headers)


def transcribe(engine: str, key: str, wav: Path, lang: str) -> str:
    req = build_request(engine, key, wav, lang)
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            data = json.loads(resp.read())
        if engine.startswith("gemini"):
            return "".join(p.get("text", "") for p in data["candidates"][0]["content"]["parts"]).strip()
        return data.get("text", "").strip()
    except urllib.error.HTTPError as e:
        return f"(error {e.code}: {e.read().decode(errors='replace')[:120]})"
    except Exception as e:  # network etc.
        return f"(error: {e})"


def norm(s: str) -> str:
    s = unicodedata.normalize("NFC", s).translate(BN_DIGITS).lower()
    s = re.sub(r"[^\w\s]", " ", s)
    return " ".join(s.split())


def cer(ref: str, hyp: str) -> float | None:
    r, h = norm(ref), norm(hyp)
    if not r:
        return None
    prev = list(range(len(h) + 1))
    for i, rc in enumerate(r, 1):
        cur = [i]
        for j, hc in enumerate(h, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (rc != hc)))
        prev = cur
    return prev[-1] / len(r)


def numbers(s: str) -> set[str]:
    return set(re.findall(r"\d+", norm(s).replace(",", "")))


def num_ok(ref: str, hyp: str) -> bool | None:
    want = numbers(ref)
    if not want:
        return None
    return want <= numbers(hyp)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--no-pull", action="store_true")
    ap.add_argument("--redo", choices=list(ENGINES))
    args = ap.parse_args()

    if not args.no_pull:
        pull()
    results_file = LAB / "results.json"
    if not results_file.exists():
        sys.exit("No voice-lab/results.json yet. Record some lines in the app first.")
    rows = [r for r in json.loads(results_file.read_text()) if r.get("ref") or r.get("wavSeconds")]

    secrets = load_secrets()
    active = [e for e, (var, _, _) in ENGINES.items() if secrets.get(var)]
    if not active:
        print("No keys in secrets.env; only Android results will be shown.")

    cache_file = LAB / "transcripts.json"
    cache = json.loads(cache_file.read_text()) if cache_file.exists() else {}
    if args.redo:
        for v in cache.values():
            v.pop(args.redo, None)

    for r in rows:
        wav = LAB / f"{r['id']}.wav"
        if not wav.exists():
            continue
        c = cache.setdefault(r["id"], {})
        for e in active:
            if e not in c:
                print(f"  {e:8} {r['id']}…", flush=True)
                c[e] = transcribe(e, secrets[ENGINES[e][0]], wav, r["lang"])
                cache_file.write_text(json.dumps(cache, ensure_ascii=False, indent=2))

    engines = ["android"] + active
    stats = {e: {"cer": [], "num": []} for e in engines}
    lines = ["# Saypurse voice test\n", "Lower error is better. **#** = every amount in the sentence came out right.\n"]
    for r in rows:
        lines.append(f"\n### {r['id']} · {r['ref'] or '(no reference typed)'}\n")
        lines.append("| Engine | Heard | Error | # |\n|---|---|---|---|")
        for e in engines:
            hyp = r.get("android", "") if e == "android" else cache.get(r["id"], {}).get(e, "")
            if not hyp:
                continue
            c, n = cer(r["ref"], hyp), num_ok(r["ref"], hyp)
            if c is not None and not hyp.startswith("("):
                stats[e]["cer"].append(c)
            if n is not None:
                stats[e]["num"].append(n)
            lines.append(
                f"| {e} | {hyp.replace('|', '/')} | {'' if c is None else f'{c:.0%}'} "
                f"| {'' if n is None else ('✓' if n else '✗')} |"
            )

    summary = ["\n## Summary\n", "| Engine | Avg error | Amounts right | Lines |", "|---|---|---|---|"]
    for e in engines:
        cs, ns = stats[e]["cer"], stats[e]["num"]
        if not cs and not ns:
            continue
        summary.append(
            f"| {e} | {sum(cs)/len(cs):.0%} | {sum(ns)}/{len(ns)} | {len(cs)} |" if cs
            else f"| {e} | — | {sum(ns)}/{len(ns)} | 0 |"
        )
    lines[2:2] = summary
    (LAB / "report.md").write_text("\n".join(lines) + "\n")
    print("\n".join(summary))
    print(f"\nFull report: {LAB / 'report.md'}")


if __name__ == "__main__":
    main()
