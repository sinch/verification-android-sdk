## Overview

Sinch offers a platform for phone number verification. It consists of different software development kits – the Sinch
SDKs – that you integrate with your smartphone or web application and cloud based back-end services. Together, they
enable SMS, Flashcall, Callout and Seamless verification in your application.

## Register an Application

1. Register a [Sinch Developer account](https://portal.sinch.com/#/signup)
2. Set up a new Application using the Dashboard, where you can then obtain an **Application Key**.
3. Enable Verification for the application by selecting: **Authentication** \> **Public** under **App** \> **Settings**
   \> **Verification**

## Add the Sinch library

The Sinch Verification SDK is available publicly on mavenCentral. To include it in your Android application, make sure
your **project** level build.gradle file contains:

```text
buildscript {
    repositories {
        google()
        mavenCentral()
        jcenter()
    }
}

allprojects {
    repositories {
        google()
        mavenCentral()
        jcenter()
    }
}
```

Now, in your **module** level build.gradle file, you can add Sinch SDK as a dependency:

```text
dependencies {
    implementation 'com.sinch.android.sdk.verification:verification-all:*.*.*'
  }
```

If your application uses all the verification methods it's easiest to add the  _verification-all_ package. If you intend
to use only specific verification types, you may include only their dependencies.

- verification-sms
- verification-flashcall
- verification-callout
- verification-seamless

##### Example:

If your application relies only on SMS verification and doesn't use any other verificaiton methods you should simply
add:

```text
dependencies {
    implementation 'com.sinch.android.sdk.verification:verification-sms:*.*.*'
  }
```

The latest version of the SDK can be checked
on [here](https://search.maven.org/search?q=com.sinch.android.sdk.verification).

## Flashcall verification

The number of the incoming flashcall is captured automatically when possible. The user can always type it in and
pass it to `verification.verify(...)`. The SDK uses every capture method available on the device at the same time:

1. **Google Play services Incoming Call Retriever** (no permissions required). Used when:
    - the device runs Android 10+ and its Play services supports the API,
    - Google allows the API for approved apps. Google states that access is restricted and has to be requested per
      app with the form linked from
      the [IncomingCallRetrieverClient](https://developers.google.com/android/reference/com/google/android/gms/auth/api/phone/IncomingCallRetrieverClient)
      reference. The API may work without approval during development, but this is not guaranteed for production,
    - an `androidx.activity.ComponentActivity` (for example `AppCompatActivity`) is passed with
      `FlashCallVerificationConfig.Builder.activity(...)` (`AutoVerificationConfig.Builder.activity(...)` for the
      auto method).

   The user is asked for consent: for the flashcall method before the verification is initiated (initiation waits
   for the user), for the auto method after initiation, only if flashcall is one of the methods returned. Use
   `incomingCallRetrieverEnabled(false)` on the config builder to never use the API.
2. **Call log**, if `android.permission.READ_CALL_LOG` is declared and granted. **The SDK no longer declares this
   permission** because it is restricted on Google Play. To keep using the call log, add it to your manifest and
   request it at runtime:

```xml
<uses-permission android:name="android.permission.READ_CALL_LOG" />
```

## Samples

A repository with fully functional samples is available
on [GitHub](https://github.com/sinch/verification-samples/tree/master/Android-Verification-SDK).

## Documentation

Full SDK documentation website together with code snippets and example usages can be
found [here](https://developers.sinch.com/docs/verification-for-android).