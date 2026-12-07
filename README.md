# Pioneer Remote

Replacement for iControlAV5. Made for the Pioneer VSX-1123. Should also work with other Pioneer receivers from 2010–2015.

Pages: Home (volume dial, front display), Input, Mode (all listening modes), Sound (MCACC, tone, phase control, Sound Retriever, dimmer), Tuner, Setup. Main zone and Zone 2.

## 1. Prepare the receiver

- Connect it to your network.
- In the receiver's setup menu, set **Network Standby** to **ON**. Without this, Power ON over Wi-Fi does not work.

## 2. Test from the PC (optional)

```
python pioneer_test.py 192.168.1.50
```

You should see lines like `PWR0`, `VOL121`, `FN25`.

## 3. Build the APK on GitHub (free, no install)

1. Create a new empty repository on github.com.
2. Upload all files in this folder, including `.github/workflows/build.yml`.
3. Open the **Actions** tab. The "Build APK" job runs on its own (about 3 min).
4. Open the finished run. Download the **PioneerRemote-apk** artifact (zip).
5. Unzip it to get `app-debug.apk`.

Or download the latest APK directly on the phone:
https://github.com/jagica/pioneer-remote/releases/latest/download/PioneerRemote.apk

Or open the folder in Android Studio and click Run.

## 4. Install on the phone

1. Copy `app-debug.apk` to the phone.
2. Tap it. Allow "Install unknown apps" for your file manager when asked.
3. Open **Pioneer Remote**, tap **Scan** (or type the IP), then **Connect**.

## Protocol notes

TCP port 8102 (falls back to 23). ASCII commands ending with CR.
`PO`/`PF` power, `VU`/`VD` volume, `xxxVL` set volume (000–185, 161 = 0 dB), `MO`/`MF` mute, `xxFN` input, `xxxxSR` listening mode.
