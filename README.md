# Bn (Android app)

Bn wraps the Bn web app (app/src/main/assets/index.html) in an Android app that can
dial USSD codes, send step-by-step replies, and read payment SMS.

## How the screens are arranged
- **Top** (ledger style): a green bar with the Bn name, a gold rule and the Auto-dial button (gold = on), then a cream band with the airtime balance in serif figures (tap to refresh). The balance is refreshed after every sale.
- **Home**: Total sales and Profit side by side with Today / All time above them, sales per day, recent activity (shows the client's name, taken from the M-Pesa message or typed on the Sell tab). The Failed card jumps to failed sales.
- **Sell**: tap an offer, type the client's phone number (and optionally their name), tap Sell. The sale is dialed straight away,
  even if Auto-dial is off, and shows under Latest. Attendants can use it too.
- **Sales**: All, **Live** (queued, dialing or waiting for Safaricom), Success, Failed. Failed shows how much is still to give back or retry; retry or mark Refunded from a sale.
- **Offers**: Normal and Advanced, with a count on each. Add an advanced offer with just its name and its USSD code (for example `*444*5*3*n*2#`); Bn then calibrates it. The price is read from the name ("250MB @ Ksh 20") or asked once, and the Safaricom price is read from the confirm screen when you confirm calibration. Offers are grouped into Active and Off; each is a card with its steps shown as
  chips and Calibrate / Steps / Edit / pause / delete buttons (advanced), or Edit / pause / delete (normal). Calibrate all sits at the top.
  A badge on the tab shows offers that were paused because calibration failed.
- **Marketing** (owner only, in the left menu): remind saved customers about your offers by SMS. See v1.68 below.
- **More** (owner only): **Reports** (paid in vs delivered vs not delivered, profit by offer, share/CSV, daily report by SMS), **Customers** (all, regulars, not back, and **Ambassadors**), **Health** (permissions, helper, battery, balance, stuck sales) and **Tools** (alerts, owner PIN, blocked numbers, backup/restore, activity history).
- **Money protection**: dialing is held when airtime cannot cover the next sale; failed sales go to the **Refund** filter in Sales; offers can have active hours (clock button on an offer); a payment for an amount with no live offer gets a text listing the closest offers.
- **Team** (owner only, now inside **More**): attendants and their sales.
- **Settings**, split into four tabs: **General** (account, theme, profit, data), **Dialing** (speed, wait,
  airtime balance, SIMs, calibrate), **Texts** (customer messages), **Phone** (USSD helper, screen off, test SMS, activity log).

## Get the APK and the install page (no computer tools needed)
1. Upload everything in this folder to a GitHub repository (the `.github` folder, the `docs` folder and
   `app/bn-debug.p12` must come too).
2. One-time: repo > **Settings** > **Pages** > under *Build and deployment* set **Source** to **GitHub Actions**.
   (Free GitHub Pages needs a public repository.)
3. Open the **Actions** tab > **Build Bn APK and publish install page** > wait for the green ticks (about 3-5 min).
   (If it did not start, press **Run workflow**.)
4. Your install page is now live at `https://YOUR-USERNAME.github.io/YOUR-REPO/`. Open it on the phone and
   tap **Install Bn for Android**. The page explains the install and the key settings, and every new build
   updates both the page and the APK automatically.

The APK is also kept as a download under the run's **Artifacts** (Bn-apk).
The page itself is `docs/index.html`; edit it on GitHub and commit to change the wording.

Every build is signed with the same key (`app/bn-debug.p12`), so a new APK installs OVER the old
one and keeps your sales, offers, settings and granted permissions. Keep that file in the repo.
(This key is for your own use; do not publish the repo's key for a Play Store app. A public repo also makes
the key public, so only install APKs you built yourself.)

## Releasing an update (users get a prompt inside the app)
1. Edit `app/src/main/assets/index.html` (this is the file the app really shows).
2. In `app/build.gradle` raise **both** `versionCode` (e.g. 4 -> 5) and `versionName` (e.g. "1.3" -> "1.4").
   The prompt only appears when `versionCode` is higher than the one on the phone.
3. Upload to GitHub and wait for the green ticks in **Actions**.
4. When users open Bn (with internet) it shows **Update available**. They tap Update, open the downloaded
   file and tap Install. Their data is kept because every build uses the same signing key.
Phones running a version older than 1.3 do not have the checker yet; install 1.3 once from the install page
and every later update will be offered automatically.

## If your GitHub link shows the wrong thing
The link only shows the install page when GitHub Pages is told to use the build. Check these in order:
1. **Settings > Pages > Source must be "GitHub Actions"** (not "Deploy from a branch"). With "Deploy from a branch"
   GitHub just shows this README or a blank page.
2. The repository must be **public** (free Pages needs that).
3. **Actions** tab: the latest run of *Build Bn APK and publish install page* must have green ticks on BOTH
   `build` and `deploy`. If it is red, open it and read the error. If there is no run at all, the `.github`
   folder was not uploaded (hidden folders are often skipped when dragging files). Upload it again.
4. Upload the **unzipped contents** to the repo root (README.md, app, docs and .github must sit at the top level,
   not inside another folder, and not as a .zip file).
5. After a green run, open `https://YOUR-USERNAME.github.io/YOUR-REPO/` and refresh (hold the reload button, or use a private tab).

## First run on the phone
Bn asks for everything it needs, one step at a time:
1. Phone, SMS and Notifications permissions. If Android shows them greyed out or "Restricted setting":
   Settings > Apps > Bn > top-right menu > **Allow restricted settings**, then reopen Bn.
2. Turn on **Bn** in Settings > Accessibility (needed to read USSD menus and type replies).
3. Battery: choose "Don't optimise".
4. Open Bn: the green top bar should show your airtime balance and the Auto-dial icon.

## Accessibility helper (restart every 10 minutes)
Android only lets an app switch its own accessibility service off and on if it has the
special permission WRITE_SECURE_SETTINGS. It can only be given once, from a computer:

1. On the phone: Settings > About phone > tap Build number 7 times > back > Developer options > turn on **USB debugging**.
2. Connect the phone to a computer (with Android platform-tools / adb installed) and run:

       adb shell pm grant com.bn.dialer android.permission.WRITE_SECURE_SETTINGS

3. Open Bn > Settings > **USSD helper**. It should say Bn restarts the helper every 10 minutes.

After that Bn will:
- switch the helper off and on every 10 minutes (it waits for a sale in progress to finish first),
- switch it back on within 2 minutes if it gets turned off,
- restart it if it is on but not responding.

Without this one-time step Bn cannot do it and instead shows a "Bn helper is off" notification.
The permission stays after app updates (same signing key), but is lost if you uninstall the app.

## Selling while the screen is off
From v1.52 normal offers and balance checks use the same wake and unlock as advanced offers, so save your PIN in Settings > Screen off for every offer to run with the phone locked.

## Selling advanced offers while the screen is off
Open Bn > Settings > **Screen off**, type your phone PIN or password and tap Save (it is stored
encrypted on the phone). Then, when a payment matches an advanced offer and the phone is locked, Bn:
1. wakes the screen,
2. types the PIN on the lock screen (using the accessibility helper),
3. dials the code and sends each step,
4. locks the phone again about 6 seconds after the last sale (it stays unlocked if more customers are queued).

Use the **Test** button in that section to check it works on your phone: it locks the phone,
then 8 seconds later wakes, unlocks and locks it again.
Works with PIN or password only (not pattern or fingerprint). If the PIN is wrong, Bn tries twice and stops,
so the phone does not get locked out.

## Calibrate advanced offers (test without selling)
Safaricom sometimes changes its USSD menus. If option 2 becomes a different bundle, a customer could get an
offer they did not pay for. **Calibrate** catches this before a customer does.

Offers > Advanced > **Calibrate** (one offer) or **Calibrate all**. Just tap it: Bn dials the code and sends every step by itself,
then shows a **list of the steps it went through** and what Safaricom answered at each one. It **stops before the last option and never sends it**,
so nothing is bought. Bn uses your own number (Settings > Calibrate offers, asked once) where the code has `n`.

What you get:
- A green tick for each step that worked, and a note that the last step was not sent. Tap **Steps** on an offer to see the list again.
- If Safaricom answers with an error, or does not answer, the list stops with a red cross and the reason.
- A failed offer is **paused automatically** (switch off in Settings > Calibrate offers), so payments
  for it fail safely instead of delivering the wrong bundle. Fix the code, then calibrate again.

Calibrate needs the screen on and the Bn USSD helper running.

## Customer messages (automatic SMS)
Bn texts the customer's own number (the one in their payment) by SMS:
- **After a successful sale:** "Your offer of Ksh{amount} has been successfully renewed."
- **When the number was already recommended:** "Hi, the number {phone} has already been recommended today. Kindly send a new number."

Edit both messages in Settings > **Customer messages**. You can use `{amount}`, `{phone}` and `{name}` (the offer name).
Each text can be switched off, and you choose which SIM sends them. Each customer gets each text only once per sale.
Other failures (no reply, menu changed, etc.) do not text the customer. Use **Send me a test** to try both on your own number.
This needs the SMS permission (Bn asks for it; after updating the app it asks once more). Each text uses a little airtime.

## Team logins (optional)
To let attendants sign in with their own accounts while you stay the owner, follow `FIREBASE-SETUP.md`
(fill `app/src/main/assets/firebase-config.js` and publish `firestore.rules`). Until you do, Bn works on one phone with no logins.

## Updating the app's screens
Edit `app/src/main/assets/index.html` on GitHub and commit. A new APK is built automatically.


## Balance, screen off and speed
- **Balance**: after every sale Bn checks the airtime balance by itself (Settings > Dialing > Airtime balance). It wakes the phone if the
  screen is off, and if the reply is missing or unreadable it tries again (up to 2 more times). Unreadable replies are written to the activity log.
- **Screen off**: both normal and advanced offers wake and unlock the phone (needs the PIN saved in Settings > Phone > Screen off), run the code, then lock it again.
- **Speed**: Balanced is now 0.4 s between steps and 0.6 s between customers (Fast 0.15 / 0.25, Careful 1 / 1.6). A normal offer no longer waits for
  Safaricom's confirmation text before the next customer starts; it only waits for the USSD reply.

## Menu changes (v1.53)
An advanced offer is paused for a changed menu only after Bn has seen the same new menu twice (once in a sale, once in its own re-check). One odd reply never pauses an offer. Calibration pauses an offer only after two real failures in a row. Deleting an offer no longer asks for a PIN.

## Repeat purchases (v1.54)
A number's first delivered purchase of the day earns commission. Any later purchase by the same number the same day is still a sale (it counts in Total sales and shows a 'Repeat, no commission' tag) but adds no profit. The airtime-hold check also treats it as full price.

## No-commission replies (v1.55)
When Safaricom replies 'You have successfully recommended ... You will not earn commission ... already been recommended today', Bn marks the sale Success (screen reply or SMS), adds no profit and tags it 'Repeat, no commission'. The Total sales and Profit cards on Home are larger with leaf-shaped corners.

## Normal offers only (v1.56)
The repeat-purchase / no-commission rule applies to NORMAL offers only. Advanced offers always keep profit = your price minus Safaricom's price, even when the same number buys again.

## Deleting needs no PIN (v1.57)
Deleting an offer, deleting a sale and clearing the sales history no longer ask for the owner PIN (the normal 'Are you sure?' box still appears). The PIN is still used for switching offers on or off, changing prices, sending texts, export and restore.

## Left menu (v1.58)
The bottom tab bar is hidden. Tap the menu button at the top left to slide out Home, Sell, Sales, Offers, More and Settings. A red dot on the button shows when a tab has a notice (for example an update in Settings).

## Best customer of the week (v1.59)
The **Best customer** tab (in the left menu, not on Home) shows the customer who spent the most on your till this week (paid sales only, totalled by phone number), with the next four underneath and last week's winner at the bottom. It resets every Monday and is not wiped by Clear sales history.

## Best customer moved to the menu (v1.60)
The best-customer card is no longer on Home. Open the left menu and tap **Best customer** (top 10 this week). In team mode it is visible to the owner only.

## Sell tab and repeat label (v1.61)
A small **Sell** tab now floats at the bottom right of the screen (hidden on the Sell page and while the menu is open). Repeat sales are labelled just "Repeat".

## Stay in Bn while codes run (v1.62)
On phones whose USSD window takes over the screen, Bn now comes back to the front when the code finishes (only when Bn was on screen as the code was dialed). For the most reliable result, open Settings > Health and tap **Allow** on "Stay in Bn while codes run" (Display over other apps).

## First-run setup guide (v1.63)
On a fresh install Bn opens a step-by-step guide: phone and SMS permission, USSD helper, battery and notifications, display over other apps, SIM and numbers, optional screen-off PIN, offers and auto-dial. Each step shows a tick once the setting is on. Existing installs are not interrupted; open the guide any time from Settings > Health > Open the setup guide.

## Faster airtime balance (v1.64)
The balance on Home drops straight away when a sale is dialed (shown with a ~ until the real balance arrives). The real check now runs about 3 seconds after a sale instead of 6, retries after 6 seconds instead of 15, gives up on a silent USSD after 30 seconds instead of 60, and is no longer starved when customers keep paying.

## Brand ambassadors (v1.65)
**More > Ambassadors** (owner only).
- Pick one **package for all ambassadors** (any normal or advanced offer) and, if you like, the **amount an ambassador pays**. Empty = the package's own price.
- **Add** an ambassador with a name and the phone number they pay with. **Pause** or **Remove** them any time (no PIN).
- When an ambassador's number pays that amount, Bn dials the ambassador package to that same number. Any other amount is handled like a normal customer's payment, and removed or paused ambassadors are normal customers again.
- Their sales show the ambassador's name. If the package is paused, the payment is kept as Failed and Retry works once it is back on.
- The list is saved with your settings, so it is included in Backup and restore.

## v1.67
- A sale that shows **Dialing** can now be deleted (Sales tab > open the sale > Delete). Bn asks first, closes the USSD window and moves on to the next customer. Check with the customer first: they may already have the bundle.
- **Sell** screen: a **Paste** button next to the phone number fills the number from the clipboard in any format (0712 345 678, +254 712 345 678, or a message that contains a number). Pasting by hand into the box is cleaned up the same way.

## Marketing tab (v1.68)
Open the left menu > **Marketing** (owner only). It texts your saved customers a tidy reminder of the offers you already have in Bn.
- **Who gets it**: Everyone, Regulars (3+ purchases), Not back in 14 days, or customers who **usually buy Data, Minutes or SMS** (worked out from what they bought before). Blocked numbers are never texted, and anyone texted in the last 1, 3 (default) or 7 days is skipped so nobody gets the same text twice in a row.
- **Offers to include**: your live offers (switched on and inside their active hours), grouped as **Data**, **Minutes** and **SMS** (the same types as the Offers tab). Tap an offer to leave it out; **All** / **None** per group.
- **What to include**: all the offers you ticked, or **only what each customer usually buys** (a shorter, cheaper text).
- **The text** is arranged for you: an opening line (`{name}` becomes the customer's first name, left out when unknown), then DATA, MINUTES and SMS blocks with one `Ksh20: Bingwa 250MB - 24hrs` line per offer, cheapest first, then a closing line (add your till number to get "Pay to Till 123456 to get yours."). Curly quotes and long dashes are swapped for plain ones so the SMS stays cheap, and a prices-in-the-name tag like `@ Ksh 20` is not repeated.
- The preview updates as you type and shows the characters, the SMS per customer and the total SMS. **Send me a test** texts it to your owner number first.
- Sending is **one tap**: no PIN and no confirmation box. It goes one by one a few seconds apart (first 200 customers per run; send again for the rest). Stop any time. The last send is remembered. Your choices are saved with your settings, so they are in Backup and restore.
- Each SMS uses airtime from your SIM, the same airtime used to sell.

## No owner PIN (v1.68)
Bn never asks for the owner PIN any more (switching or editing offers, texting customers, export, backup, restore). The PIN settings were removed from More > Tools and any saved PIN is cleared. Deleting an offer still shows the plain "Delete ...?" question.

## Sub tabs (v1.68)
Marketing is split into four sub tabs: **Offers** (tick what to promote), **Customers** (who gets it), **Message** (wording with a live preview) and **Send**. In **More** the sub tabs now wrap into a grid so Reports, Customers, Ambassadors, Health and Tools (and Team) are all visible without sideways scrolling.

## Fewer tabs in More (v1.68)
More now has four tabs (five with Team): Reports, Customers, Health, Tools. Ambassadors moved inside Customers (last button in its row). The old bulk text box in Customers was removed because Marketing does the same job better; Customers now has a button that opens Marketing.

## If Actions does nothing
See START-HERE-ACTIONS.txt. The build now runs on a push to any branch, and a visible copy of the workflow is included in case the hidden .github folder was skipped when uploading.

## v1.71 - advanced offers fix, faster unlock, balance, chart and update-tab fixes
- Advanced USSD no longer stops after the first step: each reply is typed, checked, then sent, and Bn polls the pop-up so a missed screen event can no longer stall a sale.
- The pop-up is found in any window (not only the active one) and more phone/dialer packages are recognised.
- Helper restart is safe: it never runs during a USSD session, waits until the helper has really stopped and really reconnected, and retries up to 3 times. Dialing waits for a restart and switches the helper on if it was off.
- New Turn on / Turn off buttons in Settings > USSD helper. Self-heal check runs every 30 s.
- Balance fix: a pop-up already on screen when a new code is dialed is ignored until it goes away, so an old message can no longer be read as the new airtime balance.
- Chart fix: the weekly bar graph and best-customer list now follow the live sales list, so deleted, refunded or changed sales no longer leave the graph out of step with Total sales.
- One-time repair on first launch of 1.70: rebuilds the chart from real sales and re-reads the airtime balance.
- Auto on/off still needs the one-time grant: adb shell pm grant com.bn.dialer android.permission.WRITE_SECURE_SETTINGS
- Update tab: the app now says why a check failed (no internet, page not found, unreadable file). New "Set update address" button lets you paste your install page link if the build did not include one. Pasted Bn.apk or version.json links are cleaned up automatically.
- Timings are back to the 1.68 values (unlock, lock, step speed, gap between customers).
- v1.73: new signature tab animation (chosen tab springs up with a gold ring; page cards bounce in one after another).
