# Aeonic public beta

A student budget app for iPhone. There is no personal data, key or bank session inside: everyone connects their own bank
through their own Enable Banking application, and the data stays on their iPhone.

**Connecting your bank:** [ENABLE_BANKING_SETUP.md](ENABLE_BANKING_SETUP.md) goes through it step by step. The app has the same
guide built in.

## Run it
You need Xcode and an iPhone (or the Simulator) with iOS 26 or later.
1. Open `Aeonic-public-beta.xcodeproj`.
2. Click the project → **Build Settings**, search for `APP_ID`, and change `local.sprout.public` to something of your own,
   such as `com.yourname.aeonic`. The app, widgets, shared group and background sync all follow it.
3. Under **Signing & Capabilities**, choose your Team for both **Aeonic** and **AeonicWidget**.
4. Run it, then tap **Link my bank**.

Optional Google backup: Settings → **Set up Google sign-in** lists the steps.

## The old name
The app used to be called Sprout, then Autarkic. A few hidden names still say so on purpose (`APP_ID`, the saved data file and the backup
format), so an update keeps your data and old backups still open.

Never commit a `.pem` file or a backup: they hold your keys or your data.
