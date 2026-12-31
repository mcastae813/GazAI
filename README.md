# GazAI

[![Build](https://github.com/mcastae813/GazAI/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/mcastae813/GazAI/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/mcastae813/GazAI)](https://github.com/mcastae813/GazAI/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/mcastae813/GazAI/total)](https://github.com/mcastae813/GazAI/releases)
[![Visits](https://hits.sh/github.com/mcastae813/GazAI.svg?label=visits)](https://hits.sh/github.com/mcastae813/GazAI/)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
[![License: MIT](https://img.shields.io/github/license/mcastae813/GazAI)](LICENSE)

Android fuel tracker for cars and motorcycles, inspired by Fuelio-style apps (fuel.io is closed source, so this is a from-scratch build).
Open the app, photograph the pump, done: a **free OpenRouter model** reads the total cost and liters and logs the fill-up.

See [CHANGELOG.md](CHANGELOG.md) for what changed in each version.

## Features
- Opens straight to the camera for your default vehicle; AI (plus on-device text recognition) reads the pump and adds the fill-up, with Undo
- Cars and motorcycles with make, model, year, fuel type, tank size and plate; edit or delete any time
- Choose the brand, model and year of your vehicle from drop-downs with about 4,700 cars and 1,700 motorcycles, or search ("hilux", "pulsar"). What isn't in them you can type in.
  A chosen model comes with a picture
- Your own picture of each vehicle, from the camera or the phone. You choose which part shows, and it never leaves the phone
- A light and a dark look that follow the phone's setting
- Stats: km/L, L/100km or mpg for the last fill-up vs. your average and the previous one, best/worst, trend chart, monthly spend, cost per km
- Service log with last maintenance and next-due reminders
- Fix or delete any fill-up from the Log
- Type a note ("filled the bike 8.2 L for 15.40, 12340 km")
- Share a receipt photo or text from any app: GazAI reads it and fills in the form, and nothing is added until you tap Save
- Metric/imperial, fill-ups stored on the phone (Room), your own free OpenRouter key

## Setup
1. Install the APK from the latest [release](https://github.com/mcastae813/GazAI/releases).
2. Get a free key at https://openrouter.ai/keys and paste it in on the first screen (or Settings).
3. If photos never get read, use **Settings > Test AI connection**. If it says free models are blocked, allow free model endpoints at https://openrouter.ai/settings/privacy
   (see Privacy below for what that means).

Leave the model fields blank: GazAI lists the OpenRouter models that are free and can read text or photos, and goes on to the next one if one is busy, silent or withdrawn. You can pin a model id (e.g. one ending in `:free`).

## Privacy
- Your fill-ups, vehicles, photos and settings are stored only on the phone (and in your Android backup, if it's on).
  The pictures you give your vehicles are never sent anywhere.
- The list of models is in the app, and so are the pictures of the most common ones. Pictures of other models are
  downloaded from Wikimedia Commons when they are on the screen or belong to a vehicle you chose, and are kept on the phone.
  Wikimedia then sees the phone's internet address and which picture was asked for, and nothing else about you or your
  vehicles. Switch it off in Settings > Pictures of models; you then see a drawing instead.
- Each pump photo, receipt or note that GazAI reads is sent to OpenRouter, which passes it to a free model provider,
  together with your vehicles' names, year, make and model (never the plate).
- Free model providers may log what they receive or use it for training. Allowing free model endpoints in your
  OpenRouter privacy settings means accepting that. Type the numbers in by hand for anything you'd rather not send.
- The OpenRouter key is kept out of Android's cloud backup.

## Release signing
Releases must always be signed with the same key, otherwise Android refuses to install updates.
The Release workflow reads it from two repository secrets (Settings > Secrets and variables > Actions):
- `SIGNING_KEYSTORE_B64`: the keystore file, base64-encoded (`base64 -w0 gazai-release.jks`)
- `SIGNING_PASSWORD`: its password (key alias `gazai`)

Keep a private backup of the keystore and password. To release:
1. In `app/build.gradle.kts`, set `versionName` to `x.y.z` and raise `versionCode`.
2. In CHANGELOG.md, rename `## Unreleased` to `## x.y.z - <date>`.
3. Run Actions > Release with version `vx.y.z`. It stops if the version, `versionCode` or changelog section doesn't match.

## Build
Open in Android Studio, or `./gradlew testDebugUnitTest assembleDebug`. The tests also draw every screen, light and dark, with made-up data
into `app/build/outputs/screenshots` (the `screenshots` download of a CI run). CI runs the tests and Android lint and builds a debug APK for every pull request and every push to `main` (Actions > Build APK).
Don't install a debug APK over a release one: they are signed with different keys.

## The list of models
A script makes it from Wikidata and Wikimedia Commons; see [tools/catalog](tools/catalog/README.md). To add a model that
is missing, add a line to `tools/catalog/common.tsv` with a source and run the script.

## Credits
The list of models comes from [Wikidata](https://www.wikidata.org) (CC0).

The pictures of models come from [Wikimedia Commons](https://commons.wikimedia.org) and are **not** under this project's
MIT licence. Each has its own: public domain, CC0, CC BY or CC BY-SA. Settings > Picture credits names the author and
licence of every one, with a link to the original, and so does
[credits.tsv](app/src/main/assets/catalog/credits.tsv). The ones in this repository were made smaller; the app also crops them.

The letters are [Albert Sans](https://github.com/usted/Albert-Sans), under the SIL Open Font License 1.1 ([licence](app/src/main/assets/licenses/AlbertSans-OFL.txt)). They come with the app and are not downloaded.
