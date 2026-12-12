# OCR device audit — 2026-12-12

## Verification scope
- JVM suite: parser, reconciliation, storage and statistical logic; existing fixtures are recognized text, not real camera photos.
- New Android instrumentation: generated JPEG, sideways/upside-down JPEG, gray paper, PDF, empty/corrupt input, conflicting PDF sheets.
- New Compose instrumentation: actual production entry screen with photo URI; exact submitted YDT record, review gate.
- Full APK launch and tablet-sized screenshots in portrait and landscape on API 34 and 36 emulators.
- Emulated display is not a physical Samsung Galaxy Tab S9 FE+; no physical-camera quality claims.

## Remaining product and validation gaps
| Area | Current state | Release requirement |
|---|---|---|
| Document boundary/perspective | No automatic quadrilateral/perspective stage | Detect corners; user-adjustable crop; verify tilted and off-center fixtures |
| Quality | Contrast pass exists; no calibrated blur/glare/shadow gate | Build labeled lighting/blur corpus and quality warnings; avoid rejecting readable reports |
| Publisher layouts | Alias/schema parser; no validated per-publisher layout registry | Use anonymized, permissioned real report photographs, test exact subject and topic rows |
| Regional OCR | Bounded full-image contrast and orientation passes | Add region-based recovery with coordinates and conflict quarantine |
| Source overlay | Zoomable photo review, no row bounding-box mapping | Preserve row geometry and mark uncertain/missing rows |
| PDF identity | Conflicting counts detected; disjoint sheets can still be ambiguous | Explicit identity/page grouping and selection; no cross-exam merges |
| Lifecycle | Composition-local draft state | Rotation/process-death restoration without retaining stale approval |
| Performance | Bounded image allocations; no physical-tablet benchmark | Measure latency, peak memory, scrolling and rotation on target hardware |
| Camera | Android external capture; no physical device test | Test permission denial, cancellation, real photos, EXIF and repeated scans |

Do not publish or merge based on unit tests alone. Synthetic raster cases validate the actual OCR pipeline but do not estimate field accuracy. Real publisher documents must be anonymized, and ground truth should include every D/Y/B and topic row.
