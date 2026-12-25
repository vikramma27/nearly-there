# Setup guide

How everything is put together, for whoever has to do it again. Nothing here costs money or needs a payment card.

## What exists

| Thing | Where | Who can get in |
|---|---|---|
| Code, tests, builds | GitHub `vikramma27/nearly-there` | the GitHub account |
| Watch app | folder `watch/` of the same repository, same signing key as the phone's app, or the two do not hear each other | the GitHub account |
| Landing page and APK | GitHub `vikramma27/nearly-there-app` (always public) | the GitHub account |
| Sign-in, database, invite page | Firebase project `nearly-there-app`, Spark plan | the Google account that made it |
| Live places and roads | workflows **Live data** and **Page** of `nearly-there-app`; its Pages setting must be "GitHub Actions" | the GitHub account |
| Signing key | folder `private/` on the owner's PC, and GitHub secrets | the owner |

## Keep safe

The folder `private/` holds `nearly-there.jks` and its password. **Without them no update can ever be installed over the app.** Keep a second copy outside this PC. Never put it in a repository or a chat.

## GitHub secrets of the code repository

| Name | What |
|---|---|
| `KEYSTORE_B64` | the signing key as base64 |
| `KEYSTORE_PASSWORD` | its password (key and store are the same) |
| `FIREBASE_API_KEY` | from the Firebase app settings |
| `GOOGLE_WEB_CLIENT` | the web client ID that Firebase made for Google sign-in |

## Firebase from nothing

1. Make a project on the free Spark plan. No Analytics.
2. Realtime Database: make one in Singapore, in locked mode.
3. Authentication: turn on Anonymous (with the 30-day clean-up) and Google.
4. Add an Android app with the package `app.nearlythere` and the SHA-1 of the signing key.
5. On a PC with Node.js, in the folder `firebase/`:
   ```
   npx firebase-tools@15 login
   npx firebase-tools@15 deploy --only database,hosting --project nearly-there-app
   ```
6. Read the two values for the secrets with `npx firebase-tools@15 apps:sdkconfig ANDROID <app id>`.
7. A new project also needs its ID, app ID and database address changed in `app/src/main/java/app/nearlythere/Cloud.kt`, and the link address in `AndroidManifest.xml` and `Meeting.kt`.

## Building

Every push builds the signed app and tries it on GitHub's Android phones (workflow **App**). Nothing is built on the owner's PC. The finished apps for phone and watch are the artifact `apk` of that run. How to publish it is in `MAINTENANCE.md`.
