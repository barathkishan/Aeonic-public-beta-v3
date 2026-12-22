# Connect your bank to Aeonic with Enable Banking

Aeonic reads your balance and payments through **Enable Banking**, a service that connects apps to European banks.
Each person sets up their own access once. It takes about 10 minutes.

**What you need:** the Aeonic app on your iPhone, your online banking login, and an email address. A computer makes steps 1 to 3
easier, but the iPhone's browser works too.

**The five steps:** [1. Make an account](#1-create-your-enable-banking-account) → [2. Register an application](#2-register-your-own-application) →
[3. Link your bank to it](#3-link-your-bank-account-to-the-application) → [4. Give Aeonic the key](#4-add-your-key-to-aeonic) →
[5. Connect your bank](#5-connect-your-bank-in-aeonic)

- You log in on your bank's own page. Aeonic never sees your bank password.
- Aeonic only asks to **read** your accounts. It can't move money.
- Your key stays on your own phone (the iPhone Keychain). Nothing is sent to the Aeonic developer.

---

## 1. Create your Enable Banking account

1. Go to **https://enablebanking.com/sign-in/**.
2. Enter your email address. Enable Banking emails you a link: open it and you're signed in. There's no password to choose.

## 2. Register your own application

1. In the Control Panel menu, choose **API applications** (https://enablebanking.com/cp/applications).
2. Under "Add a new application", choose **Production**, not Sandbox. Sandbox only shows test banks.
3. Leave the private key setting as it is, so your browser creates the key.
4. Fill in the form:

   | Field | What to enter |
   |---|---|
   | Application name | `My personal budget` (anything works) |
   | Redirect URL (**must match exactly**) | `https://localhost:5173/api/enablebanking/callback` |
   | Privacy policy URL and terms of service URL | `https://example.com` |
   | Data protection email | your own email address |

   The privacy policy and terms URLs aren't checked when you only connect your own accounts.

5. Tap **Register**. A key file ending in **`.pem`** is saved to your Downloads.
   **This file is like a password. Don't send it to anyone or upload it anywhere.**
6. The name of that file is your **Application ID**, so don't rename it. It looks like `12345678-90ab-cdef-1234-567890abcdef`.

## 3. Link your bank account to the application

Your new application says **Inactive**. Linking your own account switches it on.

1. Next to your application, choose **Activate by linking accounts**.
2. Pick your bank and log in as you normally do.
3. Select **every account you want to see in Aeonic**, and confirm. Accounts you don't link here can't be read later.
4. Check that the application now says **Active**.

## 4. Add your key to Aeonic

1. Save the `.pem` file to the **Files** app (AirDrop it to yourself, or use iCloud Drive).
2. Open Aeonic. On the Welcome screen tap **Link my bank**, or later go to **Settings** (the gear on Overview) **→ Bank → Set up bank access**.
3. Tap **Choose the .pem key file** and pick the file. The **Application ID** fills in from its name; if not, paste it.
4. Tap **Check and save**. Aeonic checks the key with Enable Banking. Once the list of banks opens, you can delete the `.pem` file from Files.

## 5. Connect your bank in Aeonic

1. On first setup the list of banks opens by itself. Later, go to **Settings → Connect a bank**.
2. Choose your country and bank and log in once more. The first login told Enable Banking the account is yours. This one lets Aeonic read it.
3. The bank's page closes by itself and Aeonic loads your transactions.

Access lasts up to **180 days** (some banks allow less). When it runs out, Aeonic tells you to connect again.
Banks only allow a few automatic updates a day, so Aeonic syncs at most every 6 hours.

---

## If something goes wrong

| Message | What to do |
|---|---|
| "Application isn't active" | Do step 3 again and check that the website says **Active**. |
| "This account isn't linked" | Link that account in step 3, then connect again in step 5. |
| "The redirect URL doesn't match" | Copy the redirect URL from step 2 into your application exactly. Every character counts. |
| "The application ID should look like…" | Copy the Application ID again: it's the name of the `.pem` file, without `.pem` and without spaces. |
| "iOS couldn't read that key" | Choose the `.pem` file Enable Banking downloaded, not a renamed or opened copy. |
| Your bank isn't in the list | Check the country at the top of the list and that your bank supports Enable Banking in its Control Panel. |

## Keep it private

- Never commit or share your `.pem` file. It is your key.
- To stop Aeonic's access, swipe left on the account in **Settings → Bank** and tap **Disconnect**, or remove the application in the Enable Banking Control Panel.
