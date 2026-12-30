# Suggested improvements

_Audit date: 27 December 2026. These are findings, not approved work._

## Documentation inconsistencies

1. **README used to describe an Android-only repo** and pointed at a missing `PLAN.md`. The root README now covers Android, web, and iOS. Historical plans still live under `docs/superpowers/`.
2. **STATUS.md rule 3** listed `PhotoEngine`, `PhotoAnalyzer`, `PhotoFilter`, `Look`, and `Mask`, while **AGENTS.md** also listed `Histogram` and `SuperheroCartoon`. The engine folder includes all of those files.
3. **Play listing and STATUS** still described the privacy policy as “100% offline, zero-data-collection” after Superhero cartoon started sending one photo to public models. The in-app policy and `docs/privacy-policy.html` now describe that upload. Hosted copy and the Play Data safety form still need the same wording.
4. **Build commands** in README, STATUS, AGENTS, and the Play listing assumed Gradle lived at the repo root. After the move they must run from `android/`.
5. **Home spec vs current Home**: Privacy is now on Home and in Settings. Older Home notes do not mention it.
6. **Contact sheet filters** on Home are a curated subset (Golden, News, Cassette, Slide, Portrait, Instant, Harbor, Fog, Midnight, Ember, Paper), while the editor lists every recipe. That is easy to miss when comparing screenshots to the full filter list.

## Product and release gaps

7. **`kapalens.com` is not a working public site.** `https://kapalens.com` returned HTTP 500 during release prep. Play does not require that domain, but the privacy policy still needs some public HTTPS URL.
8. **Release signing is unfinished.** `bundleRelease` builds an unsigned bundle until the owner creates a keystore and `android/keystore.properties`.
9. **Release builds omit the Hugging Face token.** Debug can read `android/.env`. Production cartoon tries may fail more often and fall back to the on-device look. Shipping the token inside the APK would leak it.
10. **Device verification is incomplete.** STATUS still lists V1, V2, Q1–Q4, and remaining bulk-export checks, including 108 MP, HEIC, and a 30-photo save.
11. **Exposure lag** during rapid slider drags is still noted in STATUS.
12. **No CI.** Pull requests are not blocked by tests or lint.
13. **Accessibility** has not had a TalkBack / VoiceOver / large-text pass.

## Cross-platform risks

14. **Three engines can drift.** Android remains the reference pipeline. Web and iOS ports should be checked against the same sample scene and a known photo after any grading change.
15. **Web Superhero cartoon** will often fail on public model calls because of browser CORS. The on-device fallback is the reliable path in the browser.
16. **iOS and web photo permissions** differ from Android’s picker. iOS needs Photo Library and Camera usage strings. The web app can only download exports; it cannot write to a system gallery.
17. **HEIC and camera-detail copy** are Android-specific today. Web and iOS should keep the same “location never included” rule when those platforms grow export metadata.

## Engineering nits

18. Lint still warns about newer Gradle, Compose BOM, and AndroidX versions. Upgrading is optional and should be a separate change.
19. `mipmap-anydpi-v26` is redundant now that `minSdk` is 29.
20. The Android sample scene uses `android.graphics`, so it cannot be reused as-is on web or iOS. Each platform draws its own contact-sheet scene.
21. Superhero cartoon’s public model list depends on third-party Hugging Face Spaces that can disappear without notice. The on-device fallback is the part Kapalens controls.

## After the Android move and the first web / iOS ports

22. **STATUS.md used to assume Gradle lived at the repo root.** It now lists `android/`, `web/`, and `ios/` commands. Historical plans under `docs/superpowers/` still use the old root paths.
23. **The privacy HTML used to say Kapalens was Android-only.** It now covers all three platforms. A public host still needs that updated copy.
24. **Web and iOS engines are ports, not the Android reference.** They should be checked against the same sample scene after any grading change.
25. **The iOS editor is thinner than Android.** Local masks can be added, but drawing on the photo, free crop handles, overlay picking, and a full curve editor still lag. PRODUCT.md remains the target.
26. **The web editor stores draft pixels in IndexedDB as number arrays.** Large photos will make drafts heavy. Blob storage would be safer.
27. **iOS Simulator services on this Mac are out of date relative to Xcode 27.3.** The iOS app compiled for a generic simulator destination, but it was not launched.
28. **The iOS app icon catalog has no 1024 px artwork yet.** The copper lens mark should be exported before any App Store listing.
29. **Web Superhero cartoon is a prototype of a hero swap.** It puts the face onto an original comic hero and calls AI only on request. Android and iOS still use the earlier cartoon flow, and the shared README, `docs/privacy-policy.html`, and Play listing describe that flow. Before release it needs the remaining heroes, automatic face detection on the web, and a way to report AI results.
