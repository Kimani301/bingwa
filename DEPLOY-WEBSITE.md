# Put the KEY-MONEY website online (Render)

## 1. Upload to GitHub (repo Kimani301/bingwa)
- Replace `website/public/index.html` with the new one in this zip.
- Add `render.yaml` at the TOP of the repo (next to `app`, `docs`, `website`).
- Do not upload the zip itself.

## 2. Create the site on Render
1. Sign up at render.com with GitHub.
2. New > Blueprint > pick the `bingwa` repo > Apply.
3. When asked for the secret values, fill in:
   - SHOP_KEY: a long secret you also type into the Bn app
   - PUBLIC_URL: leave blank for now, add it in step 3
   - DARAJA_KEY, DARAJA_SECRET, SHORTCODE, PASSKEY: for testing use the sandbox values
     (sandbox shortcode 174379 and the sandbox passkey shown on developer.safaricom.co.ke)

## 3. Set the site address
- Render shows your address, like https://key-money-site.onrender.com
- Render > the service > Environment > set PUBLIC_URL to that address (no slash at the end) > Save.
- Open the address. You should see the website with "No bundles are available" until the app connects.

## 4. Connect the Bn app
Bn app > Settings > General > Website:
- tick Sell from my website
- Website address = the Render address
- Shop key = the same SHOP_KEY
- press Test connection
Your live offers should appear on the website within 15 seconds.

## 5. Go live (after Safaricom approves your Daraja app)
In Render > Environment change:
- DARAJA_ENV = production
- DARAJA_KEY, DARAJA_SECRET = your production keys
- SHORTCODE = your head office / store number for till 3563482
- PASSKEY = your production passkey
Then make a small real test purchase (for example KSh 20 to your own number).

## Checks
- If the website says no bundles: the app is not connected or has no active offers.
- If payments do not start: check the Render Logs tab for "Daraja login failed".
- If paid orders do not dial: keep Bn open, online, with auto-dial on.
