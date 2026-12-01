#!/usr/bin/env python3
"""Phase 0 follow-up: can DeepSeek recover the right Taka amounts from each engine's
(possibly phonetically garbled) transcript? Uses voice-lab/transcripts.json and secrets.env.
"""
import json
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LAB = ROOT / "voice-lab"

# What each fixed line actually says, in Taka.
EXPECTED = {
    "01": [500], "02": [200, 180], "03": [40], "04": [3000], "05": [2000],
    "06": [150], "07": [350], "08": [450], "09": [200], "10": [5000],
    "11": [40, 60], "13": [250], "14": [100], "15": [1200], "16": [80],
    "17": [300], "18": [600],
}

SYSTEM = (
    "You read speech-to-text transcripts of a person in Bangladesh talking about money, "
    "in Bangla, English or a mix. The transcriber often mishears Bangla number words "
    "phonetically (for example 'পাশ্যা' can be পাঁচশো = 500, 'দুষো' can be দুইশো = 200, "
    "'সারে' is সাড়ে = and a half). Work out every amount of Taka mentioned. "
    'Reply with JSON only: {"amounts": [numbers in the order spoken]}'
)


def secrets() -> dict:
    out = {}
    for line in (ROOT / "secrets.env").read_text().splitlines():
        if "=" in line and not line.strip().startswith("#"):
            k, v = line.split("=", 1)
            out[k.strip()] = v.strip()
    return out


def amounts(key: str, text: str) -> list:
    body = json.dumps({
        "model": "deepseek-chat",
        "messages": [{"role": "system", "content": SYSTEM}, {"role": "user", "content": text}],
        "response_format": {"type": "json_object"},
        "temperature": 0,
    }).encode()
    req = urllib.request.Request(
        "https://api.deepseek.com/chat/completions", data=body, method="POST",
        headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json",
                 "User-Agent": "saypurse-voice-lab/0.1"},
    )
    with urllib.request.urlopen(req, timeout=60) as r:
        content = json.loads(r.read())["choices"][0]["message"]["content"]
    try:
        return [float(a) for a in json.loads(content).get("amounts", [])]
    except Exception:
        return []


def main():
    key = secrets()["DEEPSEEK_API_KEY"]
    cache = json.loads((LAB / "transcripts.json").read_text())
    engines = sorted({e for v in cache.values() for e in v})
    score = {e: 0 for e in engines}
    rows = []
    for rid, want in EXPECTED.items():
        for e in engines:
            text = cache.get(rid, {}).get(e, "")
            if not text or text.startswith("("):
                continue
            got = amounts(key, text)
            ok = sorted(got) == sorted(float(w) for w in want)
            score[e] += ok
            rows.append(f"| {rid} | {e} | {text} | {want} | {[int(g) if g.is_integer() else g for g in got]} | {'✓' if ok else '✗'} |")
    out = ["| Line | Engine | Transcript | Expected | DeepSeek read | |", "|---|---|---|---|---|---|", *rows, "",
           "| Engine | Amounts recovered |", "|---|---|"]
    out += [f"| {e} | {score[e]}/{len(EXPECTED)} |" for e in engines]
    (LAB / "amounts.md").write_text("\n".join(out) + "\n")
    print("\n".join(out[-len(engines) - 2:]))
    print("\n".join(r for r in rows if r.endswith("✗ |")))


if __name__ == "__main__":
    main()
