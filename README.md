# ColorBlendr — Pixel 8 Pro Focus Upgrade (Aider / Qwen 3B Guide)

## Target & Hard Constraints
- **Device:** Google Pixel 8 Pro (unrooted, Android 17 QPR2 Beta, Tensor G3).
- **No Root:** Never use `su`, Magisk, or root-only hooks; use Shizuku/Shevery or standard Android APIs only.
- **Model Rule:** Make small, atomic edits one file at a time; never output placeholders or truncate code.

## Pixel 8 Pro Focus Upgrade Goals
- **AMOLED True Black:** Ensure dark surfaces support pure `#000000` AMOLED black without breaking text contrast.
- **Monet / Material You Control:** Apply custom accent, chroma, and luminance overrides cleanly through the existing Shizuku/overlay pipeline.
- **Pixel 8 Pro UI Polish:** Keep controls responsive on high-refresh 120Hz OLED displays with zero layout clipping under gestures/status bar.
- **Safe Persistence:** Preserve user presets and recover cleanly if Shizuku disconnects or permissions reset.

## Finish Checklist (Work Top-to-Bottom)
1. **Audit:** Scan `src/` or `app/src/` to map the active theme engine, Shizuku bridge, and UI screens.
2. **Fix Breaks:** Resolve any Android 17 QPR2 Beta API deprecations, overlay permission checks, or crash paths.
3. **Wire Pixel Focus:** Complete AMOLED true-black toggle, accent/saturation tuning, and live preview updates.
4. **Verify:** Run the project build script (`./gradlew assembleDebug` or `./build.sh`) and fix every compiler error before finishing.

## Aider Workflow Rules
- **Read First:** Only `/add` the 1–2 files being edited right now; keep this `README.md` in `--read` mode.
- **Build Check:** After every edit, verify compilation before moving to the next checklist item.
