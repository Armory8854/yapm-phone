# YAPM for phones
A small Android app for [YAPM](https://github.com/Armory8854/yapm), made for phones with a keypad. YAPM stays the server: your episodes, positions, played marks and queue are the same here and on the web page.

It is about 100 KB, has no ads or trackers, and only talks to your own YAPM and the servers of your podcasts. It needs Android 8 or newer, or something that runs Android apps.

## Keys
| | | |
|---|---|---|
| **1** Latest | **2** Podcasts | **3** Queue |
| **4** Back 30 seconds | **5** Play or pause | **6** Forward 30 seconds |
| **7** Slower | **8** Sleep timer | **9** Faster |
| **\*** Player | **0** Search | **#** Menu |

These work everywhere, except while typing. The arrows and OK do the rest. In a list of episodes, left and right switch between all, unplayed and saved on the phone, and **#** opens the menu of the episode. The choices in a menu have numbers too. Everything also works with touch.

If a key does nothing, open **#**, **Settings**, **Test the keys** to see if the phone passes it on to apps.

## Installing
1. Run `bash build.sh`. It only needs podman, also works on a Raspberry Pi, and makes `yapm.apk`
2. Copy `yapm.apk` to the phone and open it
3. In YAPM's settings, press **Add an app**, and type YAPM's address and the code on the phone

Keep a copy of the `keys` folder. Updates only install over the old app if they are made with the same key. Put a higher number in `version` for each update.

Without https the login is not encrypted, so away from home use a VPN like Tailscale.

To use another address for the same YAPM, for example over Tailscale, open **#**, **Settings**, **Change address** on the home screen. Your login and saved episodes stay.

## Without a connection
Episodes you saved with **Save to phone** still play. Positions, played marks and queue changes are kept, and sent when YAPM can be reached again. A newer position on YAPM wins.

## Testing
`bash test/run.sh` starts a scratch YAPM, tries the syncing, then opens the app on a simulated phone and presses its keys. Pictures of the screens go to `build/shots`. It can't test real sound, or if a phone keeps playing while it is closed.

## License
YAPM for phones is under the [GNU GPL, version 3](LICENSE), the same as YAPM. The letters are [National Park](https://nationalparktypeface.com), under the [SIL Open Font License](assets/font-license.txt).

Most of the code was written with Claude, an AI from Anthropic.
