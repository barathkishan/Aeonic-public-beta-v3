# Aeonic public beta v3

A student budget app for iPhone. There is no personal data, key or bank session inside: everyone connects their own bank,
and the data stays on their iPhone.

## Start here
1. [Put the app on your iPhone](#put-it-on-your-iphone)
2. [Link your bank](ENABLE_BANKING_SETUP.md): a step-by-step guide, about 10 minutes, once. The app has a shorter version built in.

No bank in Europe, or just looking around? On the first screen choose **Import a bank or Wise CSV** or **Start empty**.

## New in v3
- **Overview:** your balance and what you can spend a day, at a glance.
- **Regular payments:** rent, subscriptions and other bills Aeonic recognises, and when they're due next.
- **Trends and comparisons:** how your spending changes from month to month, and category by category.
- **Groups:** split bills with flatmates or on a trip, see who owes what, and note repayments. You start without any groups,
  and Aeonic never picks one for you.
- **Paid in cash or with PayPal:** put a cash payment in a group, or pay a friend back with their PayPal.Me name.
- **Shop names:** payments through companies like Adyen or SumUp show the shop itself.
- **Animations:** always, once or never, in Settings.

## Share a group with friends
1. In **Groups**, make a group and open it. Tap **Invite friends**, then **Make the link**, and send it.
2. Friends with Aeonic open the link and tap **I have Aeonic**, or go to **Groups → Join with a link**. Friends without it can use the
   web page: no app, no account.
3. Tap any payment in **Transactions**, then **Split with friends**, and choose the group. Everyone sees the store, category, date,
   amount and their part. It arrives by itself, and their part counts as their own spending.

This keeps track of who owes what. It doesn't move any money: pay each other back as usual, then note it in the group.
Whoever has the link can see and change that group, so only send it to people in it.

## Put it on your iPhone
You need a Mac with Xcode, and an iPhone (or the Simulator) with iOS 26 or later.
1. Download this project (**Code → Download ZIP**) and open `Aeonic-public-beta-v3.xcodeproj`.
2. Click the project → **Build Settings**, search for `APP_ID`, and change `local.sprout.public` to something of your own,
   such as `com.yourname.aeonic`. The app, widgets, shared group and background sync all follow it.
3. Under **Signing & Capabilities**, choose your Team for both **Aeonic** and **AeonicWidget**. A free Apple ID works; the app
   then needs to be installed again every 7 days.
4. Connect your iPhone, choose it at the top of Xcode and press ▶.
5. Open the app and tap **Link my bank**.

**Updating from an earlier beta?** Keep the same `APP_ID` and Team, and your data stays.

Optional Google backup: Settings → **Set up Google sign-in** lists the steps.

## Your privacy
- Your bank key is kept in the iPhone's Keychain. Your payments are kept in the app, on your iPhone.
- Your bank data never goes to a server of ours. Aeonic talks to Enable Banking, and to an online AI or your own Google project
  only if you set that up yourself.
- Groups you share go through a small server, encrypted on your iPhone first. Only the link opens them, so the server can't read
  names, bills or amounts. Groups you don't share stay on your iPhone.
- Never share or commit your `.pem` file or a backup: they hold your key or your data.

## The old names
The app used to be called Sprout, then Autarkic. A few hidden names still say so on purpose (`APP_ID`, the saved data file and the
backup format), so an update keeps your data and old backups still open.
