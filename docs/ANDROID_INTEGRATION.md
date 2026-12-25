# Android / ROM integration

How a custom ROM (or OEM image) ships the OpenRCS host and what
privilege each feature actually needs. Stock-APK behaviour is
called out where it differs — do not promise ROM-only features
from a downloadable APK.

## Components to ship

| Component | Form | Notes |
|---|---|---|
| Host app (`org.openrcs.messenger`) | priv-app in system image | Holds default-SMS role; exposes Binder host (`HostService`). Headless use is the target shape on ROMs (no chat UI needed). |
| Front-end messenger (QUIK/Fossify fork/ours) | normal app or priv-app | Talks to host via `:sdk:binder` (same-signed / platform-signed), or embeds transport modules in-process. |
| Reference/diagnostic app | normal APK | Probe + SDK sample. Not shipped by default. |

## Priv-app permissions (host)

Install `privapp-permissions-org.openrcs.messenger.xml` alongside
the priv-app:

```xml
<permissions>
  <privapp-permissions package="org.openrcs.messenger">
    <!-- Default SMS role eligibility set (granted with the role
         to system packages; listed here for explicit images) -->
    <permission name="android.permission.READ_SMS"/>
    <permission name="android.permission.SEND_SMS"/>
    <permission name="android.permission.RECEIVE_SMS"/>
    <permission name="android.permission.RECEIVE_MMS"/>
    <permission name="android.permission.RECEIVE_WAP_PUSH"/>
    <permission name="android.permission.READ_CONTACTS"/>
    <!-- Binder host: same-signature callers. Front-ends signed
         with the platform key satisfy this without listing. -->
    <permission name="org.openrcs.messenger.BIND_HOST"/>
  </privapp-permissions>
</permissions>
```

`BIND_HOST` is defined by the host with `protectionLevel=signature`.
Platform-signed front-ends pass automatically; third-party
same-signed builds pass by certificate; everyone else needs a
consent grant (see `SECURITY.md`).

## Default SMS role

Only one app holds it. ROM shape: host is the role holder,
front-ends are Binder clients (consent grants seeded by the ROM
via the `binder-consent` prefs or auto via system-app bypass —
system apps are consented by definition in `HostService`).
Stock shape: user installs host APK and grants the role through
Android's role dialog; front-ends then need consent grants.

## RCS / IMS (privileged shape only)

Native IMS single-registration (`SipDelegateManager`,
`ProvisioningManager`, `RcsUceAdapter`) requires, on top of the
SMS role:
- `PERFORM_IMS_SINGLE_REGISTRATION` (internal|role: system
  package + SMS role),
- `ACCESS_RCS_USER_CAPABILITY_EXCHANGE` (internal|role),
- `CONNECTIVITY_USE_RESTRICTED_NETWORKS` (signature|privileged)
  for restricted-network requests.

These cannot be granted to a downloadable APK. ROM images must
also ship carrier agreeing config (ACS URL etc.) — see
`research/rcs-spike-decision.md` for the NZ/Spark findings
(no ACS configured; route currently blocked upstream).

## Carrier config notes

- Do not ship a fake ACS URL. If a carrier publishes one
  (carrier config `rcs_config_server_url_string`, iOS bundle
  `RCS/ProvisioningData/ServerURL`), revisit triggers in
  `research/rcs-spike-decision.md` apply.
- MMS works through the platform `MmsService` from a stock APK
  holding the SMS role (device-verified on Samsung); no extra
  ROM privilege needed for send. See `research/mms-send.md`.

## Verification checklist for an image build

1. Host installs as priv-app; `dumpsys package` shows it.
2. Role dialog (or ROM default-role config) assigns SMS role
   to host; front-end binds and passes `checkCaller`.
3. Probe (diagnostic app) reports IMS classes / UCE honestly.
4. SMS send/receive + MMS send verified SIM-to-SIM style on
   the target carrier before claiming support.
5. RCS: only claim what a live provisioning + exchange test
   on that carrier/device proved. Local emulator/TestRcsApp
   success is not carrier interoperability.
