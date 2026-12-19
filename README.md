# Autarkic public beta

A student budget app for iPhone, with a Mac version and an Android version. There is no personal data, key or bank
session inside: everyone connects their own bank through their own Enable Banking application.

**Connecting your bank:** [ENABLE_BANKING_SETUP.md](ENABLE_BANKING_SETUP.md) goes through it step by step. The iPhone app has
the same guide built in.

## iPhone (Autarkic-public-beta.xcodeproj)
Needs iOS 26 or later.
1. Open `Autarkic-public-beta.xcodeproj` in Xcode.
2. Click the project → **Build Settings**, search for `APP_ID`, and change `local.sprout.public` to something of your own,
   such as `com.yourname.autarkic`. The app, widgets, shared group and background sync all follow it.
3. Under **Signing & Capabilities**, choose your Team for both **Sprout** and **SproutWidget**.
4. Run it, then tap **Link my bank**.

Optional Google backup: Settings → Set up Google sign-in lists the steps.

## Android (SproutAndroid)
Open it in Android Studio and run it. Settings → Bank access asks for the same application ID and key. The Android app
still has the app's old name, Sprout.

## Mac + Python engine (campus-cash)
```
cd campus-cash
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
cp .env.example .env   # fill in ENABLEBANKING_APP_ID
# put your enablebanking.pem next to app.py
```
The Mac app looks for this folder at `~/Autarkic/campus-cash`. You can pick a different folder in its Settings.

Never commit `.env`, `*.pem`, `sprout-transfer*.json` or a backup file: they hold your keys or your data.
