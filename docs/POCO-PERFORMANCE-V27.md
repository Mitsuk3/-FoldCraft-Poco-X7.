# Astra V0.27 — fixed landscape for both launcher layouts

- Corrected locale-only Configuration override to avoid freezing orientation and window bounds.
- Fixed landscape declared for splash and main activities, with non-resizable request for those screens to reduce incompatible floating-window behavior on supported phones.
- Both themes request fixed landscape before onCreate setup and on resume/focus; Main monitors actual view dimensions in both themes.
- Expanded instrumentation coverage to Normal and JoJo. Existing game orientation and game controls unchanged.
- Device validation pending; OEM windowing policies may override orientation. This fixes identified code issues but physical root cause is not confirmed.
