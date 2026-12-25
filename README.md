# fkorea for Android

The native Android app (named **FK** on the phone) of [fkorea](https://github.com/hifebriansyah/fkorea-web) (project `../fkorea-web`), the
Korean drama server on the home network. Plain Java and Android views, with no libraries and no Gradle. It runs on Android 7.0 (API 24) and later.

## What it does

- Shows List, New and Popular from the server, and how full its disk is.
- Searches for dramas, and adds them to or removes them from My List.
- Asks the server to download episodes, and shows the state of each one.
- Plays downloaded episodes with subtitles. Tap the language to change it or turn them off; the choice is kept. Also speed control, previous and
  next episode, and a countdown to the next one.
- Plays an episode while it is still downloading. You can jump as far as the downloaded part goes, the lighter line on the seek bar.
- Is a remote control for the web page: tap the cast icon and scan the QR code the page shows, or type its six digits. A
  downloaded episode then plays on the web page. The phone's volume buttons change the page's volume.
- Changes server settings: the speed limit and automatic downloads.

The server address starts as `http://192.168.0.42:3007`; change it in the app's settings. The phone must be on the home network, and
the connection is plain HTTP. The server must listen on the network (`FKOREA_ADDR=0.0.0.0:3007`).

## Files

All code is in `src/id/situs/fkorea/`.

| File | What it is |
|---|---|
| `ApiClient.java` | Calls to the server, and the default address |
| `MainActivity.java` | Lists and settings |
| `SearchActivity.java` | Search |
| `DramaActivity.java` | One drama and its episodes |
| `PlayerActivity.java` | The video player |
| `Subtitles.java` | Reads the subtitles (WebVTT) |
| `ScanActivity.java`, `QrReader.java` | Scans the web page's code. The reader is our own and reads only that kind of code (version 2, level M) |
| `Remote.java`, `RemoteActivity.java` | The connection to the web page, and the remote control's buttons |
| `SwipePager.java`, `PullToRefreshLayout.java` | Shared screen parts |

## Build

```bash
./build_apk.sh
```

It makes `fkorea.apk`. The script looks for the Android SDK in `$ANDROID_HOME`, `/opt/android-sdk`
and `~/Library/Android/sdk`. It needs platform 34 and uses the newest build tools there. The signing key is
`~/.android/fkorea-debug.keystore`, made on the first build. Keep it: Android refuses an update signed with another key. APK files are not in git.
