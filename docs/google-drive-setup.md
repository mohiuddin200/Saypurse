# Google Drive backup: one-time Google Cloud setup

Saypurse asks Google for one permission, `drive.appdata`: a hidden folder in the Owner's Drive that only Saypurse can see. Google only lets the app ask once a Google Cloud project knows the app's package name and signing key. Until then, *Connect Google Drive* fails with a "developer error".

Nothing secret goes in the repo. An Android OAuth client has no client secret: Google recognises the app by its package name and signing certificate.

## Steps

1. Open [console.cloud.google.com](https://console.cloud.google.com) and create a project, e.g. **Saypurse**.
2. **APIs & Services → Library**: enable **Google Drive API**.
3. **Google Auth Platform → Branding** (the OAuth consent screen): app name *Saypurse*, your support email, and the privacy policy link `https://saypurse.mohiuddin.me/privacy`. Audience: **External**.
4. **Data access → Add or remove scopes**: add `.../auth/drive.appdata`. It is a non-sensitive scope, so Google doesn't need to review the app.
5. **Audience**: tap **Publish app** so that anyone can sign in, not just test users.
6. **Clients → Create client → Android**, once per build:

| Build | Package name | SHA-1 |
|---|---|---|
| Release (APK on GitHub) | `app.saypurse` | `93:A2:69:F0:9C:78:CF:EB:F1:38:87:F1:EC:3C:BC:11:F8:49:06:8F` |
| Debug | `app.saypurse.debug` | `50:EA:FE:C1:7E:BF:44:E9:37:D5:B0:EB:24:27:20:4B:1D:79:65:AC` |
| Google Play (if Play App Signing is on) | `app.saypurse` | Play Console → Test and release → App integrity → App signing key SHA-1 |

The debug SHA-1 belongs to this machine's `~/.android/debug.keystore`. Another machine has a different one.

Changes can take a few minutes to reach Google sign-in.
