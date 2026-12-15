# Changelog

All library modules share one version.

## 2.10.0 - 2026-11-24

### Added
- Flashcall: Google Play services
  [Incoming Call Retriever](https://developers.google.com/android/reference/com/google/android/gms/auth/api/phone/IncomingCallRetrieverClient)
  support, so the number is captured without call log access. Needs Android 10+, a `ComponentActivity` passed with
  `activity(...)` on the flashcall or auto config builder. Google states that access to the API is restricted to
  approved apps; request it for your app (see the README). Used together with the call log when available; manual
  entry always works.
- `incomingCallRetrieverEnabled` option on the flashcall and auto config builders and on
  `CommonVerificationInitializationParameters` (enabled by default).

### Changed
- **`READ_CALL_LOG` is no longer declared by `verification-flashcall`.** Declare it in your manifest to keep the call
  log fallback.
- A missing `READ_CALL_LOG` no longer fails initiation; the number can be entered manually.
- `FlashCallInterceptor` is created with `FlashCallInterceptorFactory` and takes capture strategies.
- `play-services-auth-api-phone` updated to 18.3.0.

### Removed
- `FlashCallStateListener` and `IncomingCallListener` (deprecated `PhoneStateListener`).
