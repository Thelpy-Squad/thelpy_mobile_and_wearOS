# Decisions (append-only)

Format: `D-0xx · YYYY-MM-DD · task · decision · reason · how to revert`.

- D-001 · 2026-10-16 · SPEC · `minSdk = 30` · Galaxy Watch 8/9 pairing requirements not confirmed yet; 30 is a safe floor for modern Wear OS companions and Keystore/biometric APIs · lower or raise in the convention plugin after the team confirms.
- D-002 · 2026-10-16 · SPEC · Icons from `material-icons-extended` Rounded set instead of Material Symbols weight 300 · no official Compose artifact for Symbols with variable weight; visual difference is small · if `material-icons-extended` is unavailable or unmaintained in the resolved Compose BOM, import the ~25 used Material Symbols Rounded (weight 300) SVGs as vector drawables behind the same `ThelpyIcons` object.
- D-003 · 2026-10-16 · SPEC · Ratings stay on the phone (not part of the session view) · project decision Q16 · add a field to the share payload and contract if the team decides otherwise.
