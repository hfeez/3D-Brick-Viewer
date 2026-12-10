# 3D Brick Model Viewer

Android viewer for BrickLink Studio (.io) designs. Build via GitHub Actions:
1. Push this folder to a GitHub repo (branch `main`).
2. Open the **Actions** tab -> "Build APK" -> wait until green.
3. Download artifact `3D-Brick-Model-Viewer-apk` -> unzip -> install `app-debug.apk`.

Attribution: three.js (MIT), LDraw parts library (CC BY 2.0, ldraw.org), BrickLink Studio.
LEGO is a trademark of the LEGO Group; this app is unofficial.

## Notes
- Landscape = fullscreen + screen stays awake. Portrait = normal. Button "⟳" in the viewer forces the other orientation.
- First launch shows only "Download library" and "Import complete.zip" (LDraw). Other menu buttons appear once the library is installed.
- If the model does not show on an old device, update Android System WebView (Huawei: via its browser/WebView update).

## Ask your teacher (GitHub models)
1. Create a **public** GitHub repo with category folders (CR, CT, EV3, SPIKE, WEDO), each holding `name.io` and a same-name thumbnail `name.jpg`.
2. Edit `app/src/main/assets/config.js` (repo, branch, path).
3. In the app: Ask your teacher -> enter the PIN -> pick a model.
Note: the PIN is only a light gate. Files in a public repo are reachable by anyone who knows the repo.
