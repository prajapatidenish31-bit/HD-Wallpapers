Wallpaper Studio — Android project

Package: com.denish.wallpaperstudio
Version: 1.2 (versionCode 3)

Current features:
- Wallpaper gallery populated from PNG files in the public GitHub repository.
- Categories, search, full-screen preview and local favourites.
- Download wallpapers and set Home screen / Lock screen / both.
- Muted looping hero video downloaded by the GitHub Actions build workflow.
- Google Mobile Ads and UMP consent flow.

Important publishing checks:
- Wallpaper image rights and permission for redistribution must be confirmed before public release.
- Add a public privacy-policy URL and developer contact details before store submission.
- A signed release APK requires the GitHub Actions secrets SIGNING_KEY_BASE64,
  RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD.
- Do not share signing secrets in chat or commit them to this repository.

Build:
GitHub Actions builds a debug APK and, when signing secrets are valid, a signed release APK.
