HOW TO UPDATE EDUPULSE ON GITHUB
1. Unzip this folder.
2. In your GitHub repository choose Add file > Upload files and upload ALL of these, replacing the old ones:
   index.html (install page), app.html (the Edupulse app), sw.js, manifest.webmanifest, and the "icons" folder
3. Commit the changes and wait 1-2 minutes.
4. People who already installed the app get the new version the next time they open it with internet.
   A banner says "A new version of Edupulse is ready" - they tap "Update now".

NEXT TIME: if you only changed the app, upload app.html alone.
In the app, tap the round-arrows icon at the top (next to the search icon) to check for and install updates.
To force every phone to refresh, also upload sw.js after changing the number in
const CACHE = "edupulse-v20"  (make it edupulse-v18, v19 and so on).
