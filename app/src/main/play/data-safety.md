# Data safety — draft answers for Play Console

Draft (AATD-19); Jon checks these against astrid.cc/privacy before submitting.

- **Collected:** account email address and name, profile photo (optional), and what the user
  writes — tasks, lists, comments, chat messages — plus files and photos they attach.
- **Purpose:** app functionality and account management only.
- **Shared with third parties:** none, except AI agents and connected services (GitHub, Google Tasks)
  the user connects and assigns work to, which Play counts as user-initiated transfers.
- **Contacts (optional, AATD-68):** collected only if the user taps Settings → Contacts → Add
  Collaborators and grants access — email, name and a phone number per contact, for *app
  functionality* (suggesting collaborators), encrypted at rest on the server, never shared. Play's
  answer: *Contacts* collected, optional, not shared.
- **Device or other IDs (ADEV-865):** a Firebase installation ID and push token, made at sign-in, so
  notifications reach the phone; for *app functionality*. The text of a notification passes through
  Google's Firebase Cloud Messaging, a service provider, which Play does not count as sharing. Play's
  answer: *Device or other IDs* collected, required, not shared.
- **Not collected:** location, advertising ID, analytics, crash
  reports — the app has no analytics or advertising SDK.
- **Encrypted in transit:** yes (HTTPS only).
- **Deletion:** in the app (Account & Access → Delete account) and on astrid.cc.
- **Ads:** none. **Target audience:** for Jon to choose (suggested 13+, not designed for children).

**For Jon to reconcile:** astrid.cc/privacy lists "usage data to improve the service". If the
server keeps usage data for the app's requests, Play wants *App activity → App interactions*
declared as collected (analytics); the app itself sends nothing beyond its API calls.
