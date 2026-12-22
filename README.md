# Tubelight Launcher for Android 12 and later

## Version 3.1.1

[Download the release and SHA-256 checksums](https://github.com/jayakrishna0023/Tubelight---Launcher/releases/tag/v3.1.1)

### What's new in 3.1.1

- **Calmer wallpapers.** New plain colors, and a plain wallpaper with no moving effects for new installs. If you update, your wallpaper and effects stay as they were.
- **App Lock covers more.** The App Lock and Hidden Apps pages and backups ask for your fingerprint or PIN once you use them. Notifications from a locked app hide their text on Home, and opening it from a notification, the music widgets or Control Center asks first.
- **Chats can't pose as payments.** A conversation inside a payment app is never shown or logged as money received.
- **Home is safer.** First setup never replaces a Home you changed, the dock is filled on a new phone and for a second user of the phone, and apps hidden in Settings leave Home and the dock.
- **Money.** Clearer Spent and Received choices. Canceling an export never removes an older file.

Choose **Notch** for Home music and incoming payment alerts. The three APKs share the regular Tubelight package, `com.nimbus.launcher`. Install one edition. The separate preview and its data stay independent.

**Upgrade compatibility** — The published APKs use the same Android development certificate as the v3.0.0 and v3.1.0 APKs in this repository. These are optimized release builds with debugging disabled. They cannot update installations signed with the original v2.9.x key. If Android reports a signature conflict, keep your existing installation and back up your settings before deciding whether to switch. Uninstalling deletes local app data.

| Edition | Home and Money | Optional notification access | Optional accessibility service |
| --- | --- | --- | --- |
| Standard | Yes | No | No |
| **Notch** | Yes | Music, chosen payment sources, badges and notification widgets | No |
| Full | Yes | Same as Notch | Lock, Recents and screenshots |

### Make Home your own

Browse seven layout diagrams sized for your grid. Tap one to review the change before applying it. Use the shortcuts at the top of Settings for Layouts, Style, Island and Shake. In Shake, enable the gesture to test sensitivity without opening a payment app.

- **Settings → Layouts & Shortcuts** adds a preset to the front of your existing pages. Use **Daylight** for a stacked clock, agenda, record player and a single strip for Search, Pay and Apps. **Payments** puts Money and quick actions together. Undo is available until another layout change.
- **Settings → Setup & Home Style** also offers a single-page Zpic style and a Minimal layout with pinned app names. Those choices replace the current pages. The design takes inspiration from [Zpic Launcher](https://github.com/SAKTHIVEL280/zpic-launcher). Pixel, iPhone, Nothing and Clean remain available.
- Hold an empty area to arrange Home. Pin a launcher action or hold an app to see the shortcuts it provides. Android may require Tubelight as the default Home app for app-specific shortcuts.
- In **App Pages**, switch between app names, an icon grid or groups. Use **Fit This Phone** to preview grid changes and adjust margins and dock spacing. **Look & Feel** includes 20 clock faces. **Wallpaper** includes 15 new designs alongside the original ten.

### Pay and keep a log

Open **Settings → Money**, use the Pay shortcut, or share text or a UPI link to **Pay & Log**. To launch it by shaking your unlocked phone on Home, enable **Shake for Pay & Log** in Money. The default two-finger gestures go left for Pay & Log and right for history. Your custom gestures take precedence.

Enter the rupee amount and purpose. Save a manual entry or open a supported payment app. With a UPI ID you can review the amount and recipient before leaving Tubelight. Complete any transaction in the payment app. The launcher records a pending entry until you mark it paid. Pending entries stay out of the spending total.

**Money** includes monthly budgets, daily charts, purpose filters, search and entry editing. Set a device lock to require authentication. The local log uses Android Keystore and AES-GCM. It is excluded from backups and lost on uninstall. **Privacy → Export CSV** creates a readable copy at a destination you choose. Treat that file as private.

### Keep the notch small

The notch only appears on Home. It uses no overlay or accessibility permission. **Settings → Dynamic Island** controls the idle pill, music and receipt previews. In Notch or Full, Android notification access covers notifications across apps. Enable it only if you want those features. Select individual trusted sources before receipt alerts can appear. Hide amounts if you share your screen.

Supported English payment notifications can appear when you return to Home within ten minutes. The waiting list is in memory. An alert can be incomplete, duplicated or forged. **Verify the deposit in your bank app.** Automatic logging is off by default. If you enable it, review entries marked as automatic. Tubelight never requests your UPI PIN.

### Build and verify

From `NimbusLauncher` with JDK 17 or 21 and Android SDK 35, run the following on Windows.

```powershell
.\gradlew.bat assembleRelease testStandardReleaseUnitTest testNotchReleaseUnitTest testFullReleaseUnitTest
```

Release APKs are in `app/build/outputs/apk/<edition>/release/`. Configure your own signing key in `keystore.properties` for distribution. Without it the build uses the local Android development certificate. Keep that certificate and private key secure for future updates.

## Earlier releases and changelog

The installation notes and island behavior below describe older versions.

Original design inspired by iOS 26 "Liquid Glass"; no Apple assets are used. Android 12+.

| File | Install from | What's different |
|---|---|---|
| `TubelightLauncher-Full-v3.0.0.apk` (**recommended**, installed on your phone over USB) | A PC over USB (`adb install -r`) | Everything: also the **Dynamic Island**, Music widget controls, red badges, double-tap lock, Screenshot, Recents |
| `TubelightLauncher-v3.0.0.apk` (standard) | WhatsApp, Drive, Files | Everything except the features above |

**Why two files:** In India, Google Play Protect blocks apps installed from WhatsApp, a browser or a file manager if they contain a **notification listener** or **accessibility service**. v1.0 had both and v1.1 still had the notification listener, so both showed "App not installed". The standard edition contains neither. Installing from a PC over USB isn't covered by that rule, so the Full edition can include them. Both editions use the same package and key, so either one updates the other and keeps your home screen.

### v3.0.0: Advanced: Pixel style, new widgets, new gestures, Focus
Ideas from [Zpic Launcher](https://github.com/SAKTHIVEL280/zpic-launcher), Pixel Launcher and PixelOS.

> **Signing note:** the v3.0.0 APKs in `releases/` were built on a PC that doesn't have the Tubelight release key, so they **can't update** a phone running v2.9.x ("App not installed"). To switch over, back up first (Settings › Backup & Restore), uninstall, install v3.0.0, then restore. A build with the original key (`keystore.properties`, see v2.2.0) updates in place.

- **Pixel style** (Settings › Setup & Home Style, also offered on first launch): a calm Home Screen like Pixel and Zpic.
  - At a Glance on the wallpaper, then empty space, one row of your most-used apps and the Google search bar.
  - A dock with no shelf, round icons and no names under widgets.
  - Every other app stays in the App Library (swipe up).
- **Material You:**
  - **Appearance › Match Wallpaper Colours:** the accent follows your wallpaper's Material You colour.
  - **Widgets › Material You (Pixel):** tonal widget cards in those colours.
  - **Dock › Dock Background:** turn the shelf behind the dock off.
- **New widgets** (Add Widget, hold a widget for its options):
  - **Clock Styles:** nine faces. Stacked, Bold, Two-tone, Editorial, In Words ("quarter to nine"), Segment, Rings, Flip Cards and Minimal Analog. Digits roll in when the minute changes.
  - **Stopwatch:** Start, Pause, Lap and Reset. It keeps counting while you're in other apps, even after Tubelight restarts.
  - **World Clock:** up to four cities with day/night dials. Hold › Choose Cities and type "London, Dubai, Tokyo".
  - **Countdown:** days until a date you pick, with a dot for each week left.
  - **Checklist:** tap an item to tick it off. Done items move to the bottom; hold › Clear Done Items.
  - **Noughts & Crosses:** a quick game against Tubelight, with a running score.
- **New gestures** (Settings › Gestures):
  - **Pinch In** edits the Home Screen.
  - **Pinch Out** opens Add Widget.
  - **Two-finger swipe up** opens Control Center.
  - **Two-finger swipe down** opens the Notification Centre.
  - Each one can open any action or app.
- **New gesture actions:** Add Widget, Camera, Torch, Assistant, Voice Search and Focus Mode on/off.
- **Focus** (Settings › Mindful Pause & Focus):
  - **Daily limits:** hold an app › Set Daily Limit (1–20 opens a day). After the limit it asks first, with "Open Once More".
  - **Focus Mode:** apps with a Mindful Pause or a daily limit ask "Stay focused?" before opening.
- **Three more page effects:** Carousel, Parallax and Swing (16 in total).
- **Building:** `./gradlew assembleStandardDebug -PsideBySide` installs a test copy (`com.nimbus.launcher.preview`) next to your real Tubelight.

### v2.9.1: bank-safe mode
Bank and UPI apps (YONO SBI, iMobile, Paytm...) refuse to open while an accessibility service from outside the Play Store is on, or while Developer options are on.
- **When you open a bank or UPI app from Tubelight** with Tubelight Gestures on, Tubelight offers "Turn Off & Open", which switches Gestures off first. If Developer options are on, it reminds you to turn them off too.
- **Settings › Setup & Home Style:**
  - **Bank-Safe Mode** turns Tubelight Gestures off.
  - The Tubelight Gestures row turns it back on.
  - **Developer Options Are On** appears when they are, and opens the page to switch them off.
- **No tricks:** Tubelight doesn't hide from or fool banking apps' security checks. The standard APK has no accessibility service at all, so it never trips them.

### v2.9.0: Screen Time matches Digital Wellbeing, guided setup
- **Screen Time counted exactly like Digital Wellbeing:** one app at a time, stopping the moment another app opens, the app closes, or the screen turns off or locks. Before, an app could keep counting while the screen was off, or count twice when it had several screens open.
- **Guided setup on first launch:** six short steps, each with Allow or Skip.
  1. Default Home app
  2. Tubelight Gestures (Dynamic Island)
  3. Notification access
  4. Usage access
  5. Calendar and Contacts (Android's own pop-ups)
  6. Home style: iPhone, Nothing or Clean

  It continues where it left off when you come back from each settings screen.
- **Works on:** any phone running Android 12 or newer. The Dynamic Island fits corner, centre and no-hole cameras.

### v2.8.1: dock apps picker, Screen Time access
- **Dock apps:** Settings › Dock now lists your apps. Tick up to 4 or 5 to put them in the dock, in the order you pick, or use "Phone, Messages, Browser, Camera" to reset it. The Nothing and Clean styles fill an empty dock automatically.
- **Screen Time:** when Usage access is off, the widget says "Tap to allow Usage access" and the tap opens that setting. Once it's allowed, it shows today's time, counted like Digital Wellbeing, and a tap opens Digital Wellbeing.

### v2.8.0: answers in App Library search, Empty Space to place widgets anywhere
- **App Library search answers directly:** calculator ("12*8" gives "= 96"), conversions, instant answers ("15% of 2400", "time in london") and actions ("timer 10 min"). Tap an answer to copy it. "Ask Claude / ChatGPT / Gemini" appear for other questions, and "Search everywhere" opens the full search.
- **Empty Space widget:** an invisible block (Tiny 1×1, Mini 2×1, Slim 4×1, Small 2×2, Medium 4×2). Put it above or beside other widgets to place them anywhere on the page, even in the middle. While you edit the Home Screen it shows a dashed outline, so you can resize or drag it. Add it from Settings › Home Screen › Add Empty Space, or from the widget picker.
- **More sizes:** Notifications and Mail go up to Large 4×4, Calendar up to Tall 4×3, and Notes up to Large 4×4.

### v2.7.0: Setup & Home Style
- **Setup & Home Style** (top of Settings, also offered on first launch):
  - **Pick a style:** iPhone (apps and widgets on pages), Nothing (no app icons: dot clock, Smart Stack, shortcuts, toggles, modes) or Clean (widgets only).
  - **Turn on features:** one row for each switch Tubelight needs, showing On or "Turn on": Default Home, Tubelight Gestures (Dynamic Island and animations), Notification access (island pop-ups, Notifications and Mail widgets, music), Usage access (Screen Time), Calendar and Modify system settings.
- **Settings** keeps your scroll position when you come back from a permission screen.
- **realme "risk found" warning:** realme shows it while USB debugging is on. It's about USB debugging, not Tubelight, and goes away when you turn USB debugging off.

### v2.6.1: safer, so phone security scanners don't flag it
realme's Phone Manager removed v2.6.0 as a "risk". This version removes the parts that look risky from outside:
- **No longer watches realme's launcher:** the Clear-all return now uses only Usage access, so no screen watching.
- **Removed permissions:** changing protected system settings, closing other apps, and asking for unrestricted battery use. Device Care's cleanup and "only in the island" pop-ups degrade gracefully, and battery settings open the normal settings page.

**Download:** [`releases/TubelightLauncher-Full-v2.9.1.apk`](releases/TubelightLauncher-Full-v2.9.1.apk) has everything, including the Dynamic Island. [`releases/TubelightLauncher-v2.9.1.apk`](releases/TubelightLauncher-v2.9.1.apk) is the standard edition, with no accessibility or notification access, which is the least likely to be flagged. If Phone Manager still warns, open it, tap the Tubelight entry and choose **Trust** or **Ignore**.

### v2.6.0: instant answers, Ask AI, Pie Menu in the App Library
- **Instant answers in search:** worked out on the phone, no internet needed. Tap an answer to copy it.
  - Percentages: "15% of 2400", "200 + 18%", "25% off 1999"
  - Tips and tax: "tip 10% on 850", "gst 18% on 1200"
  - Dates and age: "today", "days until 25 dec", "age 2001"
  - World time: "time in london", "time in dubai"
  - Chance: "flip a coin", "roll a dice", "random 1-100"
- **Ask AI:** every search offers "Ask Claude", "Ask ChatGPT" or "Ask Gemini" for whichever of those apps you have installed. Your question goes to that app only when you tap.
- **Pie Menu in the App Library:** a new button next to the App Library search bar opens the Pie Menu with your app groups and the All Apps view.

### v2.5.0: Mail widget, accurate Screen Time, easier side swipes, less battery
- **Mail widget** (Small, Medium, Tall): your latest emails from Gmail, Outlook and other mail apps, showing sender and subject. Tap one to read it, or tap the header to open your mail app. Add it from Settings › Home Screen › Add Mail Widget (there's also Add Notifications Widget).
- **Screen Time matches Digital Wellbeing:** time is now counted the way Digital Wellbeing counts it, from each time an app opens and closes since midnight. Before, it used Android's daily totals, which can include time from before midnight. The same counting is used in the app menu and Mindful Pause.
- **Side swipes are easier:** a short pull past the edge, about a tenth of the screen, or a quick flick now triggers Swipe Left or Swipe Right. Swipe Right works on the first Home page and Swipe Left on the last page, because in between a swipe changes page.
- **App Library search:** "Search everywhere for …" opens the full search, with converters, contacts, actions, Wikipedia, payments and more.
- **Less battery:** widgets no longer refresh every minute while you're in other apps. They catch up as soon as you return Home.

### v2.4.0: All Apps in the Pie Menu, live wallpaper, wake animation, new page effects
- **Pie Menu › All Apps:** tap the centre of the Pie Menu to see every app group as iPhone App Library boxes (three big icons and a mini cluster). Scroll through them, and tap a box to open the group. Swipe up still opens the App Library.
- **Live wallpaper effects:** rain when it's raining, snow when it snows, twinkling stars on clear nights, and floating light by day, matched to the weather. You can also pick one yourself in Settings › Wallpaper. They run only while Home is showing, at about 30 fps, and pause in Battery Saver.
- **Wake animation** (Nothing style): when the screen turns on, a ring of dots ripples out from the camera across the lock screen. It ignores touches, so you can unlock straight away. Turn it off in Settings › Keep Tubelight Running.
- **Three more page-swipe animations:** Stack, Accordion and Wave (13 in total).
- **Fix:** the island's lock pill no longer cuts off your battery percentage.

### v2.3.0: daily wallpaper and Wikipedia answers
- **Daily wallpaper** (from Olauncher): Settings › Wallpaper › "New Wallpaper Every Day" sets Bing's photo of the day as your Home Screen wallpaper, changed once a day when you open Home. "Get Today's Photo Now" changes it immediately. Off by default; only bing.com is contacted.
- **Wikipedia quick answers** (from Kvaesitso): every search has a "Wikipedia" row. Tap it to see a short summary in place, with "Open Article" for the full page. Nothing is sent to Wikipedia until you tap.

### v2.2.0: Tubelight Launcher, open source
- **New name:** Nimbus Launcher is now **Tubelight Launcher**. The app id stays `com.nimbus.launcher`, so updating keeps all your settings, widgets and permissions.
- **Pie Menu with app groups:** the ring now shows your groups (Favourites, Social, Payments, Food & Groceries, Entertainment...), each as a little box of icons. Slide or tap to open a group as a big box with all its apps, then tap one to open it.
- **Dynamic Island on any phone:** on phones with a centre camera (most phones) or no punch-hole, the island grows evenly on both sides of the camera. Corner cameras like the narzo 50 Pro keep the current look.
- **Search:**
  - **App Actions:** every app's own shortcuts are searchable ("new chat", "incognito", "scan QR", "new tweet"...).
  - **Tubelight Settings:** type "island", "pie", "bedtime" or "payment" to jump to that page.
- **Settings:** changing an option no longer jumps you back to the top of the page.
- **Building it yourself:** release signing details go in `keystore.properties`, which is never committed:

  ```
  storeFile=keystore/your-key.jks
  storePassword=…
  keyAlias=…
  keyPassword=…
  ```

  Without that file, release builds are signed with your debug key.

### v2.1.0: Notifications widget, charging animation, clipboard and notes in search
- **Notifications widget** (Small, Medium, Tall): your latest notifications on the Home Screen, newest first, with the app icon and "5 min ago". Tap one to open it, or tap the empty part to open realme's shade. When there's nothing new, it shows "All caught up".
- **Charging animation:** plug in while the Home Screen is open and a glowing ring fills to your battery level with a bolt and the percentage, like on iPhone. Tap to skip; turn it off in Settings › Keep Tubelight Running.
- **Search:**
  - **Clipboard:** "Paste from Clipboard" searches what you copied, or opens it if it's a link. The clipboard is only read when you tap it, so Android shows no "pasted" message otherwise.
  - **Quick notes:** "note buy milk" (or "remember …") adds a line to your Notes widget.
- **App menu:** with Usage access, long-pressing an app shows "Used 1h 12m today". Tap it to open Digital Wellbeing.
- **Why not swipe-up on icons (Nova):** it would clash with your swipe-up gesture for the App Library, so it was left out on purpose.

### v2.0.0: Digital Wellbeing, calendar agenda, search actions
- **Screen Time widget:** tapping it opens Digital Wellbeing (Google's, or realme's). Hold it for "Allow Usage Access" if the widget can't show your time yet.
- **Weather widget:** "Open Weather App" was added to its long-press menu. Taps on Weather everywhere (the widget, the Smart Stack card, At a Glance) open realme Weather.
- **Calendar widget, now an agenda** (like Kvaesitso):
  - The Medium size shows your next three events with their calendar colours, "Today 4:00 PM" or "Tomorrow", and the Small size shows the next one. Tap an event to open it.
  - Without calendar access it shows the month as before. Hold › "Show My Events" to allow access.
- **Search actions** (like Siri and Kvaesitso): "timer 10 min", "5 min timer", "alarm 6:30 am", "wake me at 7", "torch", "flashlight off". The action only runs when you tap it.
- **Smoother:** on your phone, janky frames dropped from 10.3% to 6.7%, and the slowest frames from 89 ms to 69 ms, after the drawing change in v1.7.

### v1.9.0: ideas from GitHub's launcher-application projects
I read the first 40 of the 278 projects on github.com/topics/launcher-application and added the Android ideas Tubelight was missing:
- **Pie Menu** (from PieLauncher): your favourite apps on a ring. Slide toward one and let go, or tap it. Set it on any gesture in Settings › Gestures › Pie Menu. It uses your Shortcut Apps.
- **Mindful Pause** (from Siempo, a wellbeing launcher):
  - Before a distracting app opens, you get a few calm seconds: a breathing circle, how many times you've opened the app today, and your time in it today (with Usage access).
  - "Not now" closes it. After 5 seconds you can still open the app, and it then opens straight away for 10 minutes.
  - Turn it on for an app with long-press › Add Mindful Pause, or in Settings › Mindful Pause (Instagram, Snapchat, YouTube and similar apps are suggested).
- **Search by icon colour** (from Cyclauncher): type "red", "blue apps" or "green" to find an app when you remember its icon but not its name.
- **Voice launch** (from SwypLauncher): tap the mic in Search and say "open WhatsApp" (or "WhatsApp kholo"). Anything else you say becomes a search.
- **Clear all, again:** realme can also leave you on its recents screen after Tubelight is closed, for example right after unlocking. Tubelight now goes Home in that case too. It only does this right after Tubelight restarts or right as you unlock, so opening recents yourself still works.
- **Fixes:**
  - The currency converter now uses a backup rates source and says when it can't get rates.
  - The Mini Google search bar fits "Search".
  - Conversion searches no longer offer Contacts.

### v1.8.0: ideas from open-source launchers (Lawnchair, Kvaesitso, Neo Launcher)
- **At a Glance** (as on Lawnchair and Pixel): the date and weather drawn straight on your wallpaper. Underneath is what matters next:
  - the song playing
  - charging or low battery
  - your next calendar event, with "in 25 min" when it's close
  - your next alarm
  - a Mode that's on, or "Bedtime at 11 PM"

  The Slim size (4×1) shows the most important item; Medium (4×2) shows three. Tap any line to open it. Add it from Settings › Home Screen › Add At a Glance, and allow calendar events on the row below that one.
- **Smarter search** (as in Kvaesitso):
  - **Unit converter, offline:** "5 km to miles", "70 kg", "30 c in f", "2 gb in mb", "3 acres in sqft", and more.
  - **Currency converter:** "100 usd to inr", "₹500 in usd". Rates come from open.er-api.com at most twice a day; nothing about you is sent. Tap a result to copy it.
  - **Contacts:** after you allow it once, people appear as you type. Tap one to call.
- **Rename apps** (as in Neo Launcher and Lawnchair): long-press any app › Rename. The new name shows on the Home Screen, in the App Library and in search. "Original Name" puts it back.

### v1.7.1: realme Weather, Food group, no double pop-ups
- **Weather:**
  - Tapping the Weather widget opens realme's own Weather app.
  - The city prompt (hold the widget › Change City) has **Use My Location**. It asks for approximate location once, then finds your city by itself.
- **Food & Groceries:**
  - **App Library:** a new group with Swiggy, Zomato, Zepto, Ownly and other food apps, the ones you open most first. Shopping is now its own group.
  - **Food widget** (Slim, Small, Medium): a meal-time greeting (Breakfast, Lunch, Dinner...) with your food apps.
  - **Smart Stack:** shows the Food card by itself at lunch (12–2 PM) and dinner (7–10 PM).
  - **Search:** typing "food", "order", "dinner", "pizza", "grocery" and so on shows a Food & Groceries group with the apps' own shortcuts.
- **No more double notifications:** "Only in the Island" (Settings › Dynamic Island) turns off realme's own pop-up banner while the island shows new messages.
  - The banner comes back in full-screen apps, where the island hides, and whenever the island is off.
  - It needs a one-time permission over USB: `adb shell pm grant com.nimbus.launcher android.permission.WRITE_SECURE_SETTINGS`.

### v1.7.0: smoother, stays your launcher after Clear all, Payments, Google search bar
- **Smoother scrolling.** Before, every widget redrew all of its contents on every frame of a page swipe; the dot clock alone drew 175 dots per frame. Now each widget keeps a recorded copy of its contents, and only the glass behind it is redrawn while pages move. When Android is short on memory, Tubelight also frees the Smart Stack's hidden cards and the widgets' saved drawings.
- **Stays your launcher after Clear all.** realme's recents screen is part of realme's own launcher, so after Clear all it could leave you on realme's Home Screen. Tubelight now notices realme's Home appearing and comes straight back. It only reacts to realme's Home activity, never its recents screen.
  - Turn it on or off in Settings › Keep Tubelight Running.
  - That page also has shortcuts to Don't Optimise Battery and realme's app battery settings. There, turn on Allow background activity and Allow auto launch so realme closes Tubelight less often.
- **Payments:**
  - **App Library:** a Payments group with your UPI and bank apps.
  - **Search:** the payment apps appear under Suggestions. Typing "pay", "scan", "upi", "bank" or "recharge" shows actions such as Scan any QR code, Pay phone number and Bank transfer. These are the apps' own shortcuts.
  - **Pay widget** (Mini, Slim, Small, Medium): Scan & Pay opens Google Pay's QR scanner in one tap. It also shows the next action and your payment apps.
  - **Settings:** pick the payment app in Settings › Home Screen › Payment App.
- **Google search bar** (Mini 2×1 or Slim 4×1): tap to search Google, tap the mic for voice search, tap the camera for Google Lens.
- **Adding widgets from Settings:** Settings › Home Screen › Add Google Search Bar or Add Pay Widget puts them at the top of page 1. This works even when the layout is locked.
- **Dynamic Island:**
  - "₹500 received" and "₹120 paid" pills for UPI, bank and bank-SMS notifications (tap to open them).
  - A pill when a Mode turns on, such as "Sleep on".
  - A padlock with your battery level when the screen wakes on the lock screen. It swings open when you unlock.
- **Screen-off animation:** double-tap to lock folds the screen like an old TV, into a line and then a dot. You can turn it off in Settings › Keep Tubelight Running.

### v1.6.3: Echo Music by default, smaller widgets you can resize
- **Music App** (Settings › Home Screen › Music App). When nothing is playing, the Music widget and the Smart Stack's music card show and open **Echo Music**. You can pick any other app.
  - While a song plays, the widget controls whichever app is playing it.
  - When several apps have paused music, Echo Music's is shown first.
- **Smaller sizes:**
  - Music: **Mini (2×1)** with artwork, title and play/pause, and **Slim (4×1)** with previous/play/next and a thin progress line.
  - Shortcuts, Quick Toggles and App Suggestions also come in Slim (4×1).
- **Resize Widget**: long-press any widget to pick a size: Mini, Slim, Small, Medium or Large, whichever that widget supports. Android app widgets can also be Tall (4×3).
- **Placing widgets**: hold a widget and drag it to any spot. Drag it to the screen edge to move it to another page. Widgets flow like on iPhone, so the others move out of the way.

### v1.6.2: Nothing-style Home Screen and automation widgets
- **Nothing-Style Home Screen** (Settings › Home Screen) is now two clean pages with no app icons. Every app lives in the App Library (swipe up).
  - Page 1: the dot-matrix clock, a **Smart Stack** and 8 big app shortcuts.
  - Page 2: **Quick Toggles**, **Modes** and **Screen Time**.
- **Smart Stack** (2×2 or 4×2) picks the right card by itself:
  - Music while something is playing.
  - Battery while charging or when the battery is low.
  - Weather in the morning.
  - App suggestions during the day.
  - Screen Time in the evening and in Sleep.

  Swipe up or down on it (or tap its dots) to choose a card yourself. Tubelight keeps your choice for 30 minutes, then goes back to automatic. It draws the existing widgets, so it costs almost no extra memory.
- **Quick Toggles** (Nothing-style round buttons; 2×2 or 4×2):
  - Wi-Fi, Bluetooth and Internet show their state and open Android's panels.
  - Torch, Silence (Do Not Disturb), Ring/Vibrate and Auto-rotate switch directly.
  - Battery Saver shows its state.

  States update only when Android reports a change, never while drawing.
- **Modes** (Personal, Sleep, Work, Driving), as a widget and in Settings › Modes & Automation:
  - **Sleep**: Do Not Disturb (alarms and calls from favourites still ring), vibrate and a dim screen.
  - **Work**: Do Not Disturb and vibrate.
  - **Driving**: sound on, and opens Maps.
  - **Personal** puts everything back the way it was.
- **Automatic Bedtime** (off by default) switches to Sleep at bedtime (9 PM–1 AM) and back at wake-up (5–9 AM). It uses two inexact alarms a day: no background service and no wake locks. If you leave Sleep yourself, it stays off until the next night.

### v1.6.1: back to realme's own pull-down

At your request, the Tubelight pull-down panel (Notification Centre and Control Center in every app) has been **removed**. Swiping down from the top shows **realme's own** notification shade and Quick Settings again, in every app:
- On the Home Screen, pulling down also opens realme's shade (Quick Settings from the top-right).
- Swiping down on the Dynamic Island opens realme's notifications.
- "Double-tap the status bar to lock" was part of that panel and is gone too. Double-tapping empty space on the Home Screen still turns the screen off.
- Tubelight Gestures is back to receiving events from Tubelight only.

### Latest changes (v1.6 update)

- **Battery.** Measured on your phone since the last full charge, Tubelight used only **46 s of CPU in 7 h 48 min**; it isn't one of the battery drainers. What used the battery: **WhatsApp kept the phone awake for 3 h 21 min**, Google Maps used GPS, Google Play services ran in the background, plus Chrome, Amazon and Snapchat (camera). Tubelight is now lighter still:
  - The island's music waveform runs at 8 fps, and not at all in Battery Saver.
  - Live timers redraw once a second.
  - Nothing runs while idle.
- **Apps no longer restart because of Tubelight.** Tapping the Device Care widget, or the old "Boost RAM" tile, used to close every background app. Now those open Device Care. Cleaning RAM is only behind a clear button in Device Care. The Home Screen also remembers its page after Android restarts Tubelight.
- **Island notifications:** swipe left or right to dismiss at once, swipe down to open realme's notifications, swipe up to close.
- **Nothing-style Home Screen** (Settings › Home Screen › Nothing-Style Home Screen):
  - A dot-matrix clock, Weather, **Screen Time** (Digital Wellbeing: today's total and top apps; needs Usage access) and round **Shortcuts** to 8 apps (choose them in Settings › Home Screen › Shortcut Apps).
  - Every app moves to the App Library.
- **Swipe shortcuts on the Home Screen:** swipe **left** (on the last page) opens **WhatsApp** and swipe **right** (on the first page) opens **Chrome**. Change either in Settings › Gestures to any app or action, or back to "App Library / Today View".

### New in v1.6

- **Dynamic Island on the exact camera.** Tubelight reads realme's own camera-hole position (`ro.oplus.display.screenhole.positon` = 72,39 to 139,106 on the narzo 50 Pro 5G), so the island now sits exactly on the camera.
- **Live Activities in the island:**
  - Phone calls, with a call timer when the dialer provides one.
  - Clock timers and stopwatches, with a live countdown.
  - Navigation, and downloads with a progress ring.
  - Headphones connecting.
  - Low battery.
  - A padlock that opens when you unlock.
- **Swipe down on the island** to open realme's notification shade.

Turn these on or off in Tubelight Settings › Dynamic Island.

### New in v1.5

- **Dynamic Island around your top-left camera** (Full edition). It reads the camera position from the screen cutout. It shows:
  - Music: album art and a live waveform, and a tap opens the full player with seek and controls.
  - New notifications, which drop out of the camera; tap to open, swipe up to dismiss.
  - Charging and Silent/Vibrate.

  It hides in landscape and stays tiny and touch-through when idle. Fine-tune it in Settings › Dynamic Island.
- **Notification Centre** (optional since v1.6.1: assign it to a Home Screen swipe in Settings › Gestures):
  - A big clock with your notifications grouped by app as frosted cards.
  - Tap to open, swipe sideways to clear, ✕ then *Clear* to clear all.
- **Control Center network card**: Wi‑Fi or mobile data, signal quality, estimated link speed and live ↓/↑ speed.
- **Clean Up Home Screen** (Settings › Home Screen): removes every app icon and leaves live widgets (Weather, Music, Calendar…) and the dock. Apps live in the App Library.
- **Music widget** (2×2 and 4×2) with artwork, progress and controls.
- **Lighter and faster**:
  - Releases its views when Android asks for memory.
  - Music artwork is downscaled to 192 px.
  - Nothing animates while idle.
  - Home settles in from slightly larger when you come back from an app or unlock, as on iOS.

  On your phone Tubelight uses about **60 MB**, against **233 MB** for realme's System Launcher, and 0% CPU when idle.

To use the island, turn on **Settings › Additional settings › Accessibility › Tubelight Gestures** and **Notification access › Tubelight Launcher**.

### New in v1.4 (from taking apart realme's System Launcher 14.0.62 on your phone)

I pulled `OplusLauncher.apk` from your narzo 50 Pro (realme UI 5.0, Android 14) and read all 1,748 of its feature strings. Tubelight now covers every home-screen feature it has, except realme's own Recents screen and Breeno cards:

- **Reachability** (realme "Icon pull-down"): swipe down on the lower half of the Home Screen and the whole screen slides down, so the top row is within thumb reach. Tap the empty top area, swipe up or press Home to bring it back.
- **4 more page transitions** (realme's Roll, Flip, Tilt and Card): 10 in total in Settings › Home Screen › Page Transition.
- **App name size**: Off, Small, Default or Large (Settings › Home Screen › App Names).
- **Blue dot on new apps** (iOS): newly installed apps show a blue dot before their name until you open them.
- **App Library sorting** (realme drawer "Sort apps"): A–Z, Recently installed or Most used, with chips at the top of the list. You can also turn off the automatic keyboard.
- **App opening animation**: Zoom from Icon (iOS), Reveal or System Default (Settings › Performance).

### New in v1.3

- **Large Folders** (a realme UI 4 feature): long-press a folder › Make Large Folder. It becomes 2×2 and its apps open with one tap.
- **Live Clock and Calendar icons** (an iOS feature): the Clock icon ticks, and the Calendar icon shows today's date.
- **Page transitions:** Slide, Cube, Depth, Zoom, Rotate, Fade (Settings › Home Screen › Page Transition)
- **Pinch in** with two fingers to edit the home screen (a realme gesture)
- **Weather widget**, small and medium with a 4-day forecast, using live Open-Meteo data. Tap it and type your city.
- **App Lock:** long-press an app › Lock with Fingerprint, or Settings › App Lock
- **Perspective Zoom:** the wallpaper moves slightly as you tilt the phone (Settings › Wallpaper)

## Install on your phone

1. Send `TubelightLauncher-v2.9.1.apk` to the phone (WhatsApp "Message yourself" works), or use the USB method below for the Full edition.
2. Tap it and choose **Install**. If asked, allow **Install unknown apps**. If a Play Protect sheet appears, tap **More details › Install anyway**.
3. Open **Tubelight Settings** (new grey gear icon) and tap **Set as Default Home App**.
   Or go to Settings › Apps › Default apps › **Home screen** › Tubelight Launcher.
4. Press Home. Tubelight builds your home screen automatically (Phone, Messages, Chrome and Camera in the dock).

### Optional permissions (each unlocks one feature)

| Permission | What it unlocks | Where |
|---|---|---|
| Notification access | Red badges on icons and **Now Playing** in Control Center | Tubelight Settings › Notification Badges |
| Accessibility › *Tubelight Gestures* (Full edition only) | Double-tap to lock, screenshot tile, recent apps | Tubelight Settings › Gestures |
| Modify system settings | Brightness slider and rotation lock in Control Center | Asked the first time you use them |
| Do Not Disturb access | DND tile | Asked the first time you tap it |
| Usage access | "Most used today" in Device Care | Device Care |

If Android says a setting is **"Restricted"** (Android 13+ does this for sideloaded apps), open App info › Tubelight Launcher › ⋮ › **Allow restricted settings**, then try again.

### Getting the Full edition (optional)

On realme UI: go to Settings › About device › Version and tap **Build number** 7 times. Then go to Settings › Additional settings › Developer options and turn on **USB debugging**. Connect the phone, set USB to **File transfer**, and tap **Allow** on the phone. Then run this from this folder:

`adb install -r TubelightLauncher-Full-v2.9.1.apk`

Finally, go to Settings › Accessibility › **Tubelight Gestures** and turn it on.

## How to use it

| Gesture | Action (all changeable in Settings › Gestures) |
|---|---|
| Pull down on the home screen | realme's **notification shade** (tap the search pill above the dock for **Spotlight**) |
| Pull down from the top-right area | realme's **Quick Settings** |
| Swipe down on the lower half | **Reachability** (one-handed) |
| Swipe up | **App Library** |
| Swipe right from page 1 | **Today View** widgets |
| Swipe left past the last page | **App Library** (automatic categories plus an A–Z list) |
| Double-tap empty space | Lock screen |
| Long-press an app | Menu: shortcuts, Edit Home Screen, Share, App Info, Hide, Remove/Delete |
| Long-press empty space | Jiggle mode: drag to rearrange, drop onto an app to make a folder, drag to the edge to change page, **+ Widget**, **Done** |

## Features

- Squircle icons, plus Default, Dark and Tinted icon styles (uses Android 13 themed icons), icon packs, 6 shapes, adjustable size
- Grid sizes 4×5, 4×6, 5×6 and 5×7; a 4- or 5-icon glass dock; labels on or off; layout lock
- Liquid Glass dock, folders, widgets and pills, with live blur behind Spotlight, menus and folders
- 10 built-in gradient wallpapers, your own photo, or the system wallpaper. Wallpapers dim in dark mode, and you can also apply them to the lock screen.
- Widgets: Clock, Date & Time, Calendar, Batteries, Device Care, Suggestions, Notes, plus **any Android widget**
- Light, dark and automatic themes, 10 accent colours, solid or glass widgets, Reduce Transparency
- **Device Care**: health score, RAM boost, storage and battery details (temperature, health, voltage, cycles), 90 Hz shortcut, system animation speed, auto-launch manager, heaviest apps
- Hidden apps, backup/restore to a JSON file, and "Add to Home Screen" support for Chrome and WhatsApp shortcuts

## Performance on the Dimensity 920

- Requests the panel's highest refresh mode (90 Hz) on the home screen
- Every icon is rendered once at its exact size and cached on disk, so a cold start loads in about 0.5 s
- Glass samples a pre-blurred wallpaper instead of blurring each frame. While scrolling, only panels on visible pages redraw.
- No AndroidX or third-party libraries. The APK is about 390 KB, shrunk with R8, and uses about 33 MB of RAM.

**Biggest speed boost for the whole phone:** set system animations to 0.5x. Device Care › System Animation Speed shows a one-time ADB command:
`adb shell pm grant com.nimbus.launcher android.permission.WRITE_SECURE_SETTINGS`

**realme tips:** Settings › Display › Screen refresh rate › **High** (90 Hz). Allow Tubelight background activity in battery settings, and lock it in Recents.

## Honest limits (Android rules, not bugs)

- Apps can't toggle Wi-Fi, Bluetooth or mobile data directly on Android 10+, so those tiles open the system panel.
- "Boost RAM" can only close *cached* background apps, so how much it frees varies.
- realme's own Recents screen and gesture animations still come from realme UI.

## Build from source

Requires Android Studio (JDK 21, SDK 35). The project is in `NimbusLauncher/`: run `gradlew assembleRelease`, and the output is `app/build/outputs/apk/release/app-release.apk`.
Signing: put your release key details in `NimbusLauncher/keystore.properties` (not committed). **Keep your key safe:** future updates must be signed with the same key to install over an earlier version.
If Gradle says *"Unable to establish loopback connection"* on this PC, the fix is already in `gradle.properties` (`-Djdk.net.unixdomain.tmpdir`).
