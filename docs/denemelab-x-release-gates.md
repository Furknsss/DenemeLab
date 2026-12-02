# DenemeLab X development status

Product scope: professional exam records, analytics, visualizations, timing, verified YKS references and data integrity. No study scheduling or spaced-repetition workflows in the main navigation. Legacy records remain intact.

## Cloud activation (not deployed or validated against a live project)
1. Register Android application ID `com.denemelab.preview` in the intended DenemeLab Firebase project.
2. Place its Android configuration at `app/google-services.json` locally or supply it via a protected CI secret. Do not commit service account keys or signing files. Builds without config remain offline.
3. Enable Email/Password Firebase Authentication and Cloud Firestore. Deploy the owner-scoped rules in `firebase/firestore.rules` after checking they do not replace rules needed by any other app in the same project. Validate with the emulator and two different accounts before production.
4. Open settings, sign in and verify email, then explicitly select synchronization. Only after a successful first sync can the foreground automatic option be enabled.
5. The sync transaction merges a known baseline, local and remote records. Concurrent incompatible edits block rather than overwrite. Archive size is capped at 600 KB pending per-record transport. Local data is retained on failures. Automatic sync runs on app composition/record changes, not a guaranteed background worker.
6. A local archive is bound to one Firebase account. Account switching is deliberately blocked from uploading the previous user's local archive. Manual export/recovery is available; account migration needs a separately reviewed workflow.
7. Cloud sync currently includes exam records, not legacy photo files, profile or target. Export the local JSON and original files before changing devices.

## Score integrity
Historical reference: [ÖSYM 2026 YKS Sayısal Bilgiler, page 13](https://dokuman.osym.gov.tr/pdfdokuman/2026/YKS/SB/sayisal_ykdd21072026.pdf). Historical cumulative placement-score counts are used directly, not interpolated to claim exact ranks. The 2026 result report's correct-answer descriptive statistics are not interchangeable with the net-score statistics required for standardized scoring. A calibrated and independently validated net-to-score model is still a release gate.

## Release gates (not claimed complete)
- Android unit suite, signed upgrade test from the installed legacy APK, data migration and restore validation.
- Real Firebase integration, emulator rules tests, device-to-device scenarios and recovery.
- Room or equivalent transactional database migration and photo retention/restore.
- Real publisher-report OCR accuracy audit, device memory profiling and page-selection UX.
- Phone and tablet UI review, accessibility, frame-time and startup benchmarks.
- No claims of 100% completeness or flawless performance until measured.
