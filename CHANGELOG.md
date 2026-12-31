# Changelog

All notable changes to GazAI. Versions follow the GitHub release tags.

## 0.6.0 - 2026-12-30

### Added
- Brand, model and year are drop-downs when you add or edit a vehicle, with about 4,700 cars and 1,700 motorcycles. You
  see only the models of the brand you chose, most of them with a picture, and those that are common in Panama and Latin
  America come first. Searching the brands also finds models, so "hilux" or "pulsar" fills in both
- If your brand, model or year isn't there, you can type it in
- A model you choose shows its picture in the Garage, Stats and Log. Your own picture always comes first. The picture is
  of the model, so yours may look different. 19 common models, such as the Toyota RAV4 and Hyundai Accent, have a picture
  for each group of years, and it changes with the year you choose
- The list, and the pictures of the most common models, work without internet. Other pictures are downloaded from
  Wikimedia Commons when they are on your screen, and kept on the phone. You can switch that off in Settings
- Picture credits in Settings name who made each picture and its licence. Under the large picture in the Garage you can
  tap for the same

### Changed
- The app is about 13 MB larger because of the pictures

The vehicles you already have are not changed.

## 0.5.0 - 2026-12-30

### Added
- A new look on every screen: light and calm, with your vehicle's picture across the top of the Garage, new icons and
  its own lettering. There is a matching dark version, and the app follows your phone's setting as before
- Your own picture for each vehicle is easy to find: on the large picture in the Garage, in each vehicle's menu, and in
  the form when you add or edit a vehicle. Take a photo or choose one from the phone, move and zoom it until the right
  part shows, replace it or remove it. Pictures stay on the phone and are never sent to the AI
- The Garage shows each vehicle's average, and for your default vehicle also the cost per km or mile and what you spent
  this month
- "Type in a fill-up" in the Log goes straight to the form without opening the camera

### Changed
- The round camera button in the middle of the bottom bar replaces the Fuel up tab. It opens the camera right away. Close
  the camera to pick a photo, write a note or type the numbers. If you had already started a fill-up, it takes you back to
  that instead
- In the Garage, tap a vehicle or its three dots to edit it, change its picture, make it the default or delete it
- In the Log, tap a fill-up or service to edit or delete it. Fill-ups are grouped by month
- In Stats, tap the vehicle's name to see another vehicle
- Save settings appears at the bottom of Settings as soon as you change something
- Large numbers have a comma for thousands, and dates in lists read like 28 Dec 2026

### Fixed
- A vehicle form you were filling in is no longer lost when Android closes GazAI while the camera or photo picker is open
- On first start, an AI key you typed but didn't save is now saved together with your first vehicle
- After saving a fill-up, the screen moves up to show the result, with Undo

## 0.4.2 - 2026-12-30

### Fixed
- Notes and pump photos are read again with today's free AI models. GazAI looked for models by names that are no longer
  free, so it ended up asking models that were busy, never answered, or used up their answer limit thinking. It now goes
  by what OpenRouter's list says each model can do, so it doesn't depend on names that go out of date
- Music models are never asked any more. They looked free (no price per word) but have a price per request, so a typed
  note could have cost a few cents if your OpenRouter account has credits
- Models are asked to answer without thinking first, or to think only briefly if they can't skip it
- A model that doesn't answer within 25 seconds (60 for one you typed in Settings) is skipped, so it no longer uses up
  the whole 2 minutes
- A busy model is asked once more a few seconds later, for at most two models per attempt

### Changed
- If every photo model fails, the text found on the photo goes to models that weren't asked yet
- When reading fails, the message says whether no model answered, your free requests for today are used up, or a model
  typed in Settings is no longer offered
- The Android build tools and all the libraries GazAI uses are updated to their current versions. Nothing should look or
  work differently

## 0.4.1

### Security
- A photo shared to GazAI is only opened from another app's `content://` link. A `file://` link, or one pointing at
  GazAI's own photo cache, is ignored, so another app can't make GazAI read its own files and send them to the AI

### Changed
- A photo or text shared from another app fills in the form and waits for you to tap Save. It is never added
  automatically any more, whatever the auto-save setting says, so another app can't add a fill-up on its own
- An AI reading with a date in the future, or an odometer below the vehicle's last reading, is no longer saved
  automatically; you're asked to check it

### Fixed
- Text shared from an app that sends it as formatted text is no longer dropped
- A tank size of 0 or less is refused; it made every AI reading look bigger than the tank, so none was saved automatically
- The empty Log pointed at a "Vehicles" tab; it is the Garage tab
- The list of free AI models is downloaded again once it is an hour old. It used to stay the same for as long as
  Android kept GazAI running, with models that were withdrawn or no longer free. If the download fails, the last list
  is used
- With GazAI left open overnight, the empty Fuel up and service forms kept the date of the day before; they now move
  to today when you come back, unless you typed something

### Build and release
- The release build runs fixed versions of its GitHub Actions, checks the Gradle download against its checksum and no
  longer leaves its GitHub token on disk while it builds
- Every pull request, including those from forks, is built, tested and checked with Android lint, with read-only access
- Dependabot proposes dependency updates once a month

## 0.4.0 - 2026-11-07

### Fixed
- Fuel efficiency is no longer lost when a full fill-up in between has no odometer reading (the usual quick-add case);
  the stretch is measured from the next fill-up that has one
- Cost per km now includes fill-ups without an odometer reading, which made it come out far too low
- A fill-up shared from another app now shows up in Log and Stats when GazAI was already open
- A pump photo no longer goes to a vehicle the AI guessed; only a typed note can choose the vehicle, and never over
  one you picked
- Saving by hand while the AI was still reading could add the fill-up twice
- Reading a photo now stops after 2 minutes at most instead of trying model after model for several minutes
- A total like "1,050" is read as one thousand and fifty, not 1.05
- The vehicle you picked is kept if Android closes GazAI while the camera is open
- A vehicle photo picked while Android recreated the screen is no longer dropped
- Edge-to-edge display (Android 15 requires it): the window background and status bar icons follow dark mode, and
  the form is padded for the on-screen keyboard

### Added
- Edit a fill-up from the Log (pencil button)
- "Stop reading" button while the AI reads a photo
- AI readings that don't add up (volume x price isn't the total, more than the tank holds, or a price far from your
  last fill-up) are not saved automatically; you're asked to check them
- Deleting a fill-up or service record asks first
- "Test AI connection" also checks that a photo can be read

### Changed
- The OpenRouter key is kept out of Android's cloud backup
- The README and Settings say plainly what is sent to OpenRouter and free model providers
- The Release workflow checks that the tag matches `versionName` and that `versionCode` went up

## 0.3.0 - 2026-11-04

> **One-time reinstall:** 0.1 and 0.2 were signed with a throwaway key, so Android refuses to install 0.3
> over them ("App not installed" / "package conflicts"). Uninstall the old version once, then install 0.3.
> From 0.3 on, every release uses the same permanent key and installs as a normal update.

### Fixed
- Pump photos not being read:
  - a model that answered without any numbers counted as a success, so no other model was tried; it now moves on to the next free model
  - "reasoning" free models ran out of room before answering (answer limit raised from 500 to 1500 tokens, and their reasoning text is checked too)
  - if Android closed GazAI while the camera was open, the photo was dropped and the camera opened again; the photo is now kept and read
  - numbers like `1,234.56`, `1.234,56` and `$ 45.20` now parse
- Updates failing to install: releases are now signed with one permanent key
- Deleting a vehicle no longer happens on a single tap; it asks first and says how many fill-ups go with it

### Added
- On-device text recognition (ML Kit) reads the pump digits and is sent along with the photo; if no free photo model works, the recognized text is read by a free text model instead
- Clear error messages that say what each model did (rate limited, blocked by OpenRouter privacy settings, couldn't find the numbers...)
- "Test AI connection" button in Settings
- Shows which model read each photo
- Vehicle details: make, model, year, fuel type, tank size and plate, with an Edit button in the Garage
- First-run setup asks for your vehicle details and the OpenRouter key
- Fill-ups bigger than the vehicle's tank are not auto-saved; you're asked to check the numbers
- Automated tests for database upgrades, number parsing and fuel-efficiency math

## 0.2.0 - 2026-11-04

### Added
- App opens straight to the camera for the default vehicle; the AI reads total cost and liters from the pump photo and adds the fill-up, with Undo
- Odometer prompt after an auto-added fill-up
- Stats tab: km/L, L/100km or mpg for the last fill-up compared with the average and the previous one, best/worst, trend chart, monthly spend, cost per km
- Service log with last-maintenance info and next-due reminders
- Vehicle photos and a default vehicle

## 0.1.0 - 2026-11-02

### Added
- First release: cars and motorcycles, fuel log, consumption stats, AI fill-up entry from a note or receipt photo using free OpenRouter models, share-to-GazAI
