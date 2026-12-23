# Death Plateau for Android

The desktop client, running on a phone. It is the same game code: the build takes the client's
classes unchanged and points their desktop calls (AWT, Swing, Java Sound, the applet) at a small
stand-in written for Android (`src/main/java/shim/`). Nothing in `../src/main/java` knows it is on
a phone. Tracker: DeathPlateau-Bugs#220.

## Controls

| On the phone | In the game |
|---|---|
| Tap | Left click |
| Hold a finger still (about half a second) | Right click: the menu of options |
| Swipe on the game world | Turn the camera (the middle mouse button), as on Old School mobile |
| Swipe anywhere else (inventory, bank, scroll bars) | Left button held (moving items, scrolling) |
| Drag two fingers | Also turns the camera |
| Pinch | Zoom (the mouse wheel) |
| Keyboard button (left edge) | Shows or hides the phone's keyboard |
| Cog button (left edge, under the keyboard button) | Opens or closes the plugin panel |
| Shift button (left edge, under the cog) | Holds Shift down until tapped again; it is gold while on. With it on, holding a finger on something opens its settings (Left-click swaps, markers), and a tap counts as a Shift-click (drop an item, the bank's Shift amounts). Leaving the app turns it off |
| The world map orb (bottom right of the minimap) | Opens the world map, as on Old School mobile |
| The home button (top right of the minimap) | Teleports you home, as typing `::home` does |
| Back | Closes the plugin panel or the world map if one is open; otherwise Escape |

These follow Old School mobile. Whether a swipe turns the camera is decided where the finger comes
down: on open game world it does; on a panel, an open window or the menu it drags instead
(`Client.sceneAt`, the one method the client gained for the app).

## The plugin panel

The desktop's plugin sidebar, rebuilt from ordinary Android widgets because the Swing sidebar
cannot run on a phone. It slides in from the right, half the screen wide, so the game stays
playable beside it. The game's plugins themselves are the same ones the desktop runs.

| Tab | What it has |
|---|---|
| Plugins | Every plugin with its on/off switch, a search box, Reload and Reset overlay positions. "Settings" opens a plugin's own settings: switches, numbers, text, colours (a palette and a hex box), choices, and its lists (markers, notes and the like). "Plugin hub" at the top installs, updates and removes plugins from the hub |
| Pages | The pages plugins add to the sidebar (loot tracker, hiscores, skill calculator, screen markers and the rest), with their tabs, search, rows, pictures and buttons. Hold a row or picture for its menu |
| Settings | Death Plateau's own switches (F9 in game) |
| Display | Fixed or resizable, and the draw distance |
| Profiles | Make, use, rename and delete settings profiles, and tie one to the logged-in account. No cloud sync on a phone yet |

The panel only reads and changes plugin state on the game thread (`PluginManager.invokeOnClientThread`),
as the desktop sidebar does.

## Plugins from the hub

A hub plugin is published as a desktop jar: Java class files, compiled against the desktop
client. A phone cannot load class files at all (Android runs dex), and the plugin's `java.awt`
calls would name classes a phone does not have. So each plugin also gets a **phone build**, made
when it is published:

1. Every client release attaches `plugin-dexer.jar` (`../gradlew -p android pluginDexer`), the
   converter in `buildSrc/.../PluginDexer.java`. It carries that release's phone: the client as the
   APK has it, the app's own classes (the shim) and the list of desktop-only classes.
2. The plugin repository's CI runs it over each plugin it builds. The converter moves the plugin
   onto the shim with the same rule as the client (`Relocation`), looks up every class, method and
   field it uses the way a phone will (`Linkage`, the same check as `checkLinkage`), compiles it to
   `classes.dex` with D8, and writes a jar with the same bytes every time. A plugin that needs
   something a phone lacks (a Swing window, a desktop-only part of the client) is refused, with
   what it needs, and is then offered to desktops only.
3. The index gives the phone build as `androidUrl` and `androidSha256`, beside the desktop jar's
   `url` and `sha256`. A desktop client never reads them; the app reads nothing else
   (`HubEntry.downloadUrl`). A plugin without one is listed on the phone as having no phone version
   yet, with nothing to press.
4. On the phone, `PluginLoader` hands each jar to Android's `dalvik.system.DexClassLoader`, after
   making the file read-only, which Android 14 requires before it loads code from a file.

The hub page itself is the desktop's: the same index, the same checksums, size limits and file
names, the same order for an install (the old jar stopped on the game thread, the download checked,
the folder rescanned).

## The world map

`MapScreen` is the desktop's world map window for a phone. The minimap's world map orb opens it
(and F7 on a keyboard), through `Client.worldMapOpener`, which the app sets. It is the same map:
the squares are `WorldMap`'s, drawn by the game thread as for the desktop, and where everything
lands is `MapGeometry`'s, the arithmetic the desktop window uses too. Icons, place names, the
clue mark and the plugins' layers (quests, teleports, shortcuts and the rest) are drawn as the
desktop draws them.

`WorldMap` keeps only its last 64 squares, so `MapScreen` keeps its own: everything in view and a ring
around it, however many that is (about 150 on a 2400x1080 phone zoomed right out), at no more than the
size they are drawn.

| On the map | Does |
|---|---|
| Drag | Moves the map |
| Pinch | Zooms (2 to 16 phone pixels a tile) |
| Tap a dot or an icon | Says what it is, in the strip under the bar |
| Search | Places by name first, then icons, nearest first; the same search again steps on |
| Me | Back to the player |
| − / + | The floor below or above |
| Underground / Surface | The same place in the other band |
| ✕ or Back | Closes it |

## How it fits together

- `build.gradle` compiles the client (`../src/main/java` and `../launcher/src`) for Java 8, then
  `buildSrc/.../ClientJar.java` rewrites every reference to `java.awt`, `java.applet`,
  `javax.swing`, `javax.sound` and `javax.imageio` to the same names under `shim/`.
- The desktop-only windows (the launcher, the plugin sidebar, the world map window and a few
  others) are left out. Every place the client still names one of them is listed with its reason in
  `desktop-only.txt`; all of them sit behind a check that there is a desktop window, which there
  never is on a phone.
- `checkLinkage` (`buildSrc/.../LinkCheck.java`, its lookup in `Linkage.java`) runs before every
  APK build and fails it if any class, method or field the client uses does not exist on Android or
  in the shim. Its report is `build/reports/linkage.txt`.
- `src/main/java/deathplateau/android/` is the app: `GameActivity` (full screen, sideways),
  `Game` (starts the client the way a browser started the applet), `Screen` (the game's pixels,
  scaled onto the phone), `GameView` (touch and keyboard) and `PluginPanel` with its tabs
  (`PluginsTab`, `PagesTab`, `QolTab`, `DisplayTab`, `ProfilesTab`, drawn with `PanelUi`).

The game is 503 pixels high on every phone and scaled up to fill it. In the fixed layout it is
765x503 with black bars at the sides; in the resizable layouts it takes the phone's shape (on a
20:9 phone, 1118x503) so the panels spread to the edges.

## Building

Needs JDK 17 or newer and the Android SDK (platform 36, build tools 36.0.0). Point at the SDK in
`android/local.properties` (not committed):

```
sdk.dir=/path/to/android-sdk
```

then, from the repository root:

```bash
./gradlew -p android assembleDebug
```

The APK is `android/build/outputs/apk/debug/deathplateau-android-debug.apk`.

## Testing

`src/test/.../PhoneRunTest.java` plays the app on a pretend 2400x1080 phone under Robolectric
(Android's classes on the JVM, with real drawing), logged in to a local engine, the same way the
suites in `tools/clienttests` do. Start an engine on its own ports as those suites describe, write
its login key's modulus to a file, then:

```bash
./gradlew -p android testDebugUnitTest -PdpEnginePort=43694 -PdpWebPort=8694 -PdpRsan=rsan.txt
```

It prints ok/FAIL for each check and saves what the phone showed to `android/build/reports/phone/`.
Without `-PdpEnginePort` it is skipped. CI (`build.yaml`, the `android` job) starts an engine and
runs it on every push, and a skip there fails the job. Its hub checks install the example
Coordinates plugin from an index the test serves itself; Robolectric runs class files, not dex, so
the jar it installs there is the class-file one.

The converter has its own suite, which needs the SDK but no engine:

```bash
python3 tools/clienttests/run_plugindexertest.py
```

## Releases and the signing key

A phone only installs an update signed with the same key as the copy it already has, so the key
must stay the same for the app's whole life and must never be committed. `release.yml` attaches
`Death-Plateau.apk` to a release only when these repository secrets are set:

| Secret | What it holds |
|---|---|
| `DP_ANDROID_KEYSTORE_B64` | The keystore file, base64-encoded |
| `DP_ANDROID_KEYSTORE_PASSWORD` | The keystore's password |
| `DP_ANDROID_KEY_ALIAS` | The key's alias inside it |
| `DP_ANDROID_KEY_PASSWORD` | The key's password |

To make a key once, on your own computer:

```bash
keytool -genkeypair -v -keystore deathplateau-release.keystore -alias deathplateau -keyalg RSA -keysize 4096 -validity 36500
```

```bash
base64 -w0 deathplateau-release.keystore
```

Paste that output as `DP_ANDROID_KEYSTORE_B64` and the passwords and alias into the other three, in
the repository's Settings, Secrets and variables, Actions. Keep a backup of the keystore somewhere
safe: if it is lost, players have to uninstall the app before they can install the next version.

Until the secrets are set, releases go out as before with no APK, and the release log says so.
