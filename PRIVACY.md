# RecipeBook privacy policy

_Last updated: 11 December 2026_

RecipeBook is a recipe manager that works on your device. It has no account, no ads, no
analytics and no tracking, and the developer runs no server that receives your data.

## Data stored on your device

Your recipes, tags, shopping list and settings are stored only in the app's private storage on
your device. They are removed when you uninstall the app or clear its data.

## Network access

RecipeBook connects to the internet only when you ask it to:

- **Importing a recipe from a link.** The app downloads that web page directly from the site you
  shared or typed, to read the recipe from it. That site receives a normal web request (your IP
  address and a browser-like user agent), as it would if you opened the page in a browser.
- **Fallback reader for sites that block apps.** If a site refuses the app's request, the app may
  ask [Jina AI Reader](https://jina.ai/reader) (`r.jina.ai`) to fetch the page instead. In that
  case the address of the recipe page you are importing is sent to Jina AI. No other data is
  sent. Jina AI's own privacy policy applies to that request.
- **TikTok links.** For TikTok videos, the app asks TikTok's public oEmbed service
  (`www.tiktok.com/oembed`) for the video's caption, sending the video's address.
- **Recipe images.** Pictures are loaded from the address the recipe page gives for them.

## Backups and sharing

- **Manual backup and daily auto-backup** write a copy of your recipe database to a file or
  folder that you choose (for example Google Drive or a folder on your device). The auto-backup
  only runs when you open the app. The storage provider you pick handles that file under its own
  terms.
- **Sharing a recipe** creates a file that is sent only to the app or person you choose.
- **Reporting a bug** opens your email app with a message prefilled with the app version, your
  Android version, your device model and your language. Nothing is sent until you send that email
  yourself.

## Permissions

- **Internet:** to import recipes and load their images, as described above.

## Contact

Questions about this policy: blobet.dev@gmail.com
