<img alt="Octodroid" align="right" src="https://raw.githubusercontent.com/slapperwan/gh4a/master/app/src/main/res/drawable-xxhdpi/octodroid.png">

OctoDroid
=========
This application provides access to [GitHub](https://github.com/) and lets you stay connected with your network

Screenshots
-----------
![OctoDroid screenshots](artwork/screenshots.gif)

Recent changes
--------------
* **Material 3 Expressive UI**: Upgraded to Material `1.14.0` (`Theme.Material3Expressive.DayNight.NoActionBar`) with Dynamic Colors (Android 12+), optional pure black AMOLED dark mode, system theme default, redesigned welcome/login screen, `MaterialAlertDialogBuilder` dialogs, `MaterialSwitch` Settings toggles, and a modernized adaptive launcher icon.
* **In-app OAuth credentials**: Configure, clear, import, and export custom OAuth Client ID and Client Secret as JSON via SAF (with seamless Personal Access Token fallback and fixed anonymous API requests when no credentials are configured).
* **Faster News Feed**: Fetch `PullRequestEvent` and `PushEvent` `/compare/` calls in parallel instead of sequentially, cutting cold feed load from 15s+ to ~1.7s, with per-event error isolation.
* **New features**: Prominent **Star/Watch** buttons & Star toolbar action, native **GitHub Discussions** viewer (GraphQL, with categories, answered badge, and replies), native **GitHub Actions** runs/jobs/steps viewer (REST), archived repository indicator, tappable topic chips (`topic:<name>` search), JSON bookmark export/import via SAF, `ACTION_SEND` share target for GitHub URLs, and an "Open in browser" button on load error views.
* **Fixes & cleanups**: Fixed GitHub Blog feed (`blog.github.com/all.atom`), fixed `CreateEvent` crash without repo info, moved bookmark DB operations off the UI thread, restricted `Traceur` logging to debug builds, switched `NotificationsWorker` to `Result.retry()`, updated to `proguard-android-optimize.txt`, and fixed `rootProject.file(...)` lookup for `client.properties` / `signing.properties`.

Main features
-------------

### Repository
* List repositories
* Watch/unwatch repository
* View branches/tags
* View pull requests
* View contributors
* View watchers/networks
* View issues

### User
* View basic information
* Activity feeds
* Follow/unfollow user
* View public/watched repositories
* View followers/following
* View organizations (if type is user)
* View members (if type is organization)

### Issue
* List issues
* Filter by label, assignee or milestone
* Create/edit/close/reopen issue
* Comment on issue
* Manage labels
* Manage milestones

### Commit
* View commit (shows files changed/added/deleted)
* Diff viewer with colorized HTML
* View commit history on each file

### Tree/File browser
* Browse source code
* View code with syntax highlighting

### Gist
* List public gists
* View gist content

### Explore Github
* Public timeline
* Trending repos (today, week, month, forever)
* GitHub blog

*..and many more*

How to Build
------------
1. Install Android SDK platform & build-tools.
2. *(Optional for OAuth)* Create an OAuth app at [github.com/settings/developers](https://github.com/settings/developers) with callback URL `gh4a://oauth`, or configure credentials in-app under **Settings → OAuth app credentials**.
3. Create `client.properties` in the project root:
   ```properties
   ClientId="<CLIENT_ID>"
   ClientSecret="<CLIENT_SECRET>"
   ```
4. Build with `./gradlew assembleDebug` (or `./gradlew assembleRelease`).

Open Source Libraries
---------------------
* [android-gif-drawable](https://github.com/koral--/android-gif-drawable)
* [AndroidSVG](https://github.com/BigBadaboom/androidsvg)
* [AndroidX](https://github.com/androidx/androidx)
* [emoji-java](https://github.com/vdurmont/emoji-java)
* [GitHubSdk](https://github.com/maniac103/GitHubSdk)
* [HoloColorPicker](https://github.com/LarsWerkman/HoloColorPicker)
* [MarkdownEdit](https://github.com/Tunous/MarkdownEdit)
* [Material Design Icons](https://github.com/google/material-design-icons)
* [PrettyTime](https://github.com/ocpsoft/prettytime)
* [Recycler Fast Scroll](https://github.com/pluscubed/recycler-fast-scroll)
* [Retrofit](https://github.com/square/retrofit)
* [RxAndroid](https://github.com/ReactiveX/RxAndroid)
* [RxJava](https://github.com/ReactiveX/RxJava)
* [RxLoader](https://github.com/maniac103/RxLoader)
* [SmoothProgressBar](https://github.com/castorflex/SmoothProgressBar)

Contributions
-------------
* [kageiit](https://github.com/kageiit) - Improvements and bug fixes
* [maniac103](https://github.com/maniac103) - Improvements, bug fixes and new features
* [ARoiD](https://github.com/ARoiD) - Testing
* [extremis (Steven Mautone)](https://github.com/extremis) - OctoDroid name and the new icon
* [zquestz](https://github.com/zquestz) - Thanks for the application icon
* [cketti](https://github.com/cketti)
* [Tunous](https://github.com/Tunous) - Improvements, bug fixes and new features
