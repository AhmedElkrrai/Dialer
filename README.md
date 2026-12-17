# Dialer

A replacement phone app for Android, with its own contacts, call history and call screens, in a dark neon style.

It was made to fix two everyday annoyances with a stock dialer:

- **Accidental calls.** Scrolling Recents shouldn't ring anyone. Here, tapping a row or tile never calls. Calling takes the Call button or a swipe to the right.
- **Not knowing what a call is doing.** The call screen says clearly whether it is calling, answered or ended, so you don't have to watch for a `00:00` timer to appear.

It is a personal project, written in Kotlin and Jetpack Compose.

## UI mockups

These are the design mockups the app was built from, not screenshots. Names and numbers are made up, and the app differs in small details.

### Recents, Contacts, Favorites and Keypad

![Recents, Contacts, Favorites and Keypad screens](docs/mockups/home.png)

### Call screens

![Incoming, calling, answered and ended call screens](docs/mockups/calls.png)

### Call history

![Call history totals, call list and unsaved number](docs/mockups/history.png)

### Quiet hours

![Quiet hours settings, silenced calls in Recents and the night dial](docs/mockups/quiet.png)

## Features

**Calls**

- Full default phone app: incoming and outgoing calls with its own screens.
- Slide to answer or decline.
- Colour-coded states: amber while calling, green with a short vibration when answered, red when ended, with a Call again button.
- Mute, in-call keypad, speaker, Bluetooth, hold and contacts during a call.
- Second incoming call: decline it, or hold the current one and answer, then swap between them.
- Conference calls: merge the two, see who is in, talk to one person alone or remove them, where the network allows it.

**Contacts and lists**

- Recents with All and Missed filters, plus search.
- Contacts with search and an A–Z rail. Arabic names are displayed and searchable.
- Favorites as large tiles, using the phone's starred contacts.
- Keypad that suggests contacts as you type.
- Categories (Family, Work, Friends, and your own), saved as contact groups.

**Call history**

- Per contact or number: total calls, time talked, outgoing, incoming and missed, longest and average call, and calls per month.
- Dialer keeps its own history, so it isn't limited to what the phone's call log still holds.

**Call notes**

- Add a note during or after a call, from the history, or any time from the contact's page, which shows the latest three.
- The last note shows when that number calls again, or when you call it. It is visible on the lock screen.

**Quiet hours**

- Silences calls between two times on the days you choose. Calls are not rejected: the caller hears normal ringing.
- Favorites, chosen categories and a second call within 15 minutes can still ring.
- Silenced calls are marked in Recents.
- Start and end are set on a 24-hour night dial.

**Call blocking**

- Block a number from Recents or a contact from its page. You are asked to confirm first.
- Blocked calls are rejected without ringing or notifying, and are marked in Recents.
- Optionally block hidden numbers, or every number not in your contacts. These two rules pause for an hour after you call an emergency number.
- Calls only: texts and other apps are not affected.

**Call-back reminders**

- On a missed or declined call, tap **Remind me** and pick when: in an hour, tonight, tomorrow morning or a time of your own.
- **Decline and remind me** on the incoming screen declines the call and asks the same.
- The notification has Call, In 1 hour and Done, and shows your last note for that number, which may be readable on the lock screen.
- A list shows everything waiting. A reminder clears once you have talked to that person.

**WhatsApp**

- A button on each number of a contact goes straight to the WhatsApp chat.
- Local numbers get the SIM's country code. The button appears only if WhatsApp is installed.

**Unknown numbers**

- A "Look up in Truecaller" button appears on numbers that aren't in your contacts, in Recents and on the number's page.
- Truecaller can't be opened on a number from outside, so the number is copied and the app opens, ready for you to paste it into its search. Without the app, Truecaller's website opens instead.

**Avatars**

- 61 cartoon avatars. Each contact starts with a random young man, and you can change it by tapping the picture on the contact page.

## Privacy

The app does not request internet access, so it can't send your contacts or calls anywhere by itself. The WhatsApp button passes the number you tap to WhatsApp. The look-up button passes the number to Truecaller, or its website, only when you tap it. Backup is turned off.

| Permission | Used for |
|---|---|
| Call phone, read phone state | Placing and handling calls |
| Read and write contacts | The contact list, favorites and categories |
| Read and write call log | Recents and call history |
| Vibrate | The buzz when a call is answered |
| Wake lock | Controlling the screen during a call |
| Run at startup | Setting reminders again after a restart |
| Notifications (Android 13 and later) | Showing reminders |
| Nearby devices (Bluetooth) | Showing the name of your headset on the call screen |
| Full-screen notification | Waking the phone and showing who is calling when it is locked |

## Get the APK from GitHub Actions

No Android tools needed, only a GitHub account:

1. Fork this repository.
2. In your fork, open the **Actions** tab and enable workflows if asked.
3. Choose **Build APK**, then **Run workflow**.
4. When the run finishes, download **dialer-apk** from its summary page and unzip it.
5. Copy `app-release.apk` to the phone, open it and allow the install.

Each run signs with a new debug key, so its APK can't update an installed Dialer. You would have to uninstall first, which erases the app's own data.

## Build it yourself

You need Android Studio, or the Android SDK (compile SDK 37) with JDK 21.

On Windows:

```powershell
.\gradlew.bat :app:assembleRelease
```

On macOS or Linux:

```sh
sh gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. Install it with `adb install -r`, open Dialer, and tap **Make Dialer your phone app**.

The release build is signed with the debug key, which suits personal use. Use your own signing key before distributing it.

## Limitations

- Not tested across different devices and Android versions.
- The interface is in English only.
- There is no export or backup yet. Uninstalling removes the app's own call history, call notes, reminders, avatar choices, blocked numbers and quiet hours settings.
- Conference calls depend on the mobile network, which may refuse to merge.
- Reminders can arrive a few minutes late on newer Android versions, and battery savers may delay them.

As your default phone app it handles all your calls, so use it at your own risk.
