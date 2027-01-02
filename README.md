# YAPM for phones
A small Android app for [YAPM](https://github.com/Armory8854/yapm), for phones with a keypad and for normal smartphones. YAPM stays the server: your episodes, positions, played marks and queue are the same here and on the web page.

It is about 130 KB, has no ads or trackers, and only talks to your own YAPM and the servers of your podcasts. It needs Android 8 or newer, or something that runs Android apps.

## You need a YAPM server
This app does not work by itself. You first need [YAPM](https://github.com/Armory8854/yapm) running on a computer of your own that stays on, like a Raspberry Pi or a home server. There is no account to make, and no YAPM server run by someone else.

The server does the work, so the app can stay small:
- It keeps your podcasts, and looks for new episodes
- It remembers your positions, played marks and queue, so you can go on listening on another device
- It adds up how long you listened. The app counts too, also offline. **Stats** on the home page shows them, with a keypad it is under **#**
- It has the web page where you add podcasts, put them in groups and change every setting. The app shows the groups as folders, and can make and change them too. The app can change some of them

To start one with podman on Linux:

```
$ git clone https://github.com/Armory8854/yapm.git && cd yapm
$ bash podman.sh --build
$ bash podman.sh --start
```

Then open `http://ADDRESS:8000` in a browser, with the address of that computer, create your login, and add a podcast. [YAPM's README](https://github.com/Armory8854/yapm#installation) has the instructions for Windows and for running it without a container.

If you already have YAPM, it has to be new enough to have **Apps** in its settings. If it doesn't, update it first.

The phone has to be able to reach the server. At home that works over your Wi-Fi. Away from home you need something like [Tailscale](https://tailscale.com) on both, which also encrypts the connection. Don't open YAPM to the whole internet without https. Episodes you saved on the phone play without the server.

## Settings
**Settings**, **Downloads and playback** changes these on YAPM, for all your devices:
- How many episodes YAPM downloads, for all podcasts and for each one
- If it deletes the downloads of played episodes, and after how many days
- How far into an episode it counts as played

They need a connection, and a YAPM that is new enough. The download folder, notifications, password and podcast list are only on the web page.

## Layouts
The app picks one by itself:
- **Keypad**, for a small screen or a phone that says it has number keys
- **Touch**, for everything else. It looks like YAPM's web page on a phone. Pull a list down to refresh it. **Add** opens the web page in the browser, because the app can't add podcasts

If it picks the wrong one, change it with **Layout** in the settings.

**Only this podcast**, next to the speed in the player, gives a podcast its own speed. It is the same on YAPM's web page and your other phones. Without it, the speed counts for every podcast without its own, on this phone. It needs YAPM v1.5.

## Keys
These are for the keypad layout.

| | | |
|---|---|---|
| **1** Latest | **2** Podcasts | **3** Queue |
| **4** Back 30 seconds | **5** Play or pause | **6** Forward 30 seconds |
| **7** Slower | **8** Sleep timer | **9** Faster |
| **\*** Player | **0** Search | **#** Menu |

These work everywhere, except while typing. The arrows and OK do the rest. In a list of episodes, left and right switch between all, unplayed and saved on the phone, and **#** opens the menu of the episode. In the list of podcasts, **#** makes and changes groups. It also has **Show oldest first**, and so does the menu of an episode. Each list has its own order, the same as on the web page. **Only this podcast** at the top of the speeds in the player gives a podcast its own speed. In the stats, left and right change the period, or go to another day when the chart is chosen. The choices in a menu have numbers too. Everything also works with touch.

If a key does nothing, open **#**, **Settings**, **Test the keys** to see if the phone passes it on to apps.

## Installing
Start [the server](#you-need-a-yapm-server) first.

1. Run `bash build.sh`. It only needs podman, also works on a Raspberry Pi, and makes `yapm.apk`
2. Copy `yapm.apk` to the phone and open it
3. In YAPM's settings, press **Add an app**, and type YAPM's address (like `192.168.1.20:8000`) and the code on the phone

Keep a copy of the `keys` folder. Updates only install over the old app if they are made with the same key. Put a higher number in `version` for each update.

To use another address for the same YAPM, for example over Tailscale, open **Settings**, **Change address** (with a keypad, Settings is under **#** on the home screen). Your login and saved episodes stay.

## Without a connection
Episodes you saved with **Save to phone** still play. Positions, played marks, queue changes and speeds of podcasts are kept, and sent when YAPM can be reached again. A newer position on YAPM wins.

## Testing
`bash test/run.sh` starts a scratch YAPM, tries the syncing, opens the app on a simulated phone and presses its keys, and uses it with a finger on a simulated smartphone. Pictures of the screens go to `build/shots`. It can't test real sound, or if a phone keeps playing while it is closed.

## License
YAPM for phones is under the [GNU GPL, version 3](LICENSE), the same as YAPM. The letters are [National Park](https://nationalparktypeface.com), under the [SIL Open Font License](assets/font-license.txt).

Most of the code was written with Claude, an AI from Anthropic.
