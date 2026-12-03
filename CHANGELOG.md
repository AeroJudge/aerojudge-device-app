# Changelog

This changelog begins with the AeroJudge Device App at v26.1.0.

Earlier release notes are preserved in `CHANGELOG_legacy.md`. Repository
assembly and preserved-history migration details are documented in
`migration/README.md`.

## Latest:

- Add device discovery and Event Manager pairing, with an on-device pairing page, an EM-started request prompt, and request-time manager address lookup on port 8080. Remove the fixed Score host and port settings; existing paths and payloads stay in place.
- Make the Admin Home menu tiles easier to read and label the current event.
- Check the Event Manager's announced event ID against the saved pairing and require a recent announcement before outbound requests. Separate current-event refresh and reload, new-event pairing, and replacement-computer pairing on the device page.
- Start the pairing code when staff approve an Event Manager pairing request from an admin page.
- Enlarge and center the pairing code screen, and space the Line and Judge groups evenly with smaller visible edit buttons and full-size tap targets.
- Read figures from the 2027 sequence-first layout: sequence images in `images/`, sequence recordings in a language folder, shared device audio in `common-audio/<language>/`, and event downloads extracted to `figures/event/`. Requires figures package 2027.0.
- Take the Known sequence season from the installed figures package version (`2027.0` gives `27`); the `seasonYear` setting is no longer used and existing settings files need no change.
- Play separate pilot list instructions for global (`instructions-global.mp3`) and round-by-round (`instructions-rbr.mp3`) lists.
- Remember the selected B/C flight direction between pilots after figure 1 advances, carry it into sequence 2, and reset it when a new By Round round starts.
- Allow a first-pilot Known sequence-mode correction in an active By Round round while preserving the saved sequence 1 and adjusting that pilot's next sequence.
- Start the 26.2 app release line. The app major version is not a year; the contest season comes from the installed figures package.

*PR #32*
- Add device clock status and recovery, with timestamps for rounds and judged sequences.
- Clean up modal and popover styling, keeping pilot-start controls visible with battery warnings.
- Accept two-part app release versions while retaining existing three-part versions.

*PR #27*
- Added a shared browser gesture policy using horizontal overscroll suppression
  to prevent swipe navigation from bypassing intended kiosk workflows. Resolves issue #22.

*PR #26*
- Update pilot selection screens to have a graphical B-C selector to match Arest forms 
  and a new wrong pilot button for an easy exit to the pilot list.
- Store auto-sync preference with scoring settings, retaining the selected value
  across event loads and refreshes. Save it together with scoring mode; default
  to Off when no competition preference exists.
- Adjusted class and type text sizing on pilot selection screens for better readability.
- Added explicit Home confirmation to finish an eligible RBR Known round with
  one saved sequence for every active pilot, preserving scores and the event's
  two-sequence setting. Completion retains the Round Complete and auto-sync flow.
- Block judging input during Home completion checks and confirmations, retain
  unsaved input on cancellation/failure, and report local-data and partial save
  failures with recovery guidance.

*PR #20*
- Numeric score audio now uses three-digit tenths filenames (`000.mp3` through
  `100.mp3`), requiring figures package 2026.4. Scoring increments are unchanged.
- Added temporary figure-review flags: tap the large score area to toggle a
  raised red flag and highlight the figure in the score summary. The flag is
  hidden when unselected; the score area remains tappable.
- Redesigned the score summary for the 800x480 judge display with larger rows,
  one-decimal scores, colour identifiers and scrolling for longer sequences.
  Device scoring, navigation and caller keys are blocked while it is open.

*Mono-repo Split
- Removed duplicate figures and volume package sources, the unused figures
  assembly descriptor, and their app release triggers; package repositories
  now own those sources and releases.
- Added installed `figuresVersion` and `volumeVersion` to `/api/getinfo`;
  unavailable or invalid package metadata reports an unknown version as null.
- App releases now publish only `judge.jar`. The updater and fresh setup obtain
  `figures.zip` from the `device-figures-pkg` release and `volume_service.zip`
  from the `device-volume-svc` release; installed paths and update behavior are
  unchanged.
- Renamed `AEROJUDGE_RELEASE_API_URL` to `AEROJUDGE_APP_RELEASE_API_URL` and added
  `AEROJUDGE_FIGURES_RELEASE_API_URL` and `AEROJUDGE_VOLUME_RELEASE_API_URL`.
- Moved setup/update/recovery implementations, stored boot profiles and wallpaper
  to `device-scripts`, retaining the existing setup and updater URLs as forwarding entry points and
  preserving app-owned runtime files and existing release assets.
- Added `AEROJUDGE_SCRIPTS_RAW_BASE_URL` for script/config/wallpaper source overrides;
  existing app-source and release API overrides retain their responsibilities.
- Corrected the legacy setup command and remove the modern device-local setup
  launcher/procedure only after successful validation, retaining setup logs.

*Prior Changes*
- Added `scripts/device_identity.sh` to read and write the board identity record (build mark, board revision, serial) in the RV-3028 user EEPROM, with standalone instructions in `scripts/README.md`.
- Added `deviceSerialNumber` and `boardRevision` to `/api/getinfo`, read once at startup from the board EEPROM; null when no valid record is present.
- Fixed where the score summary page showed a raw `-3` instead of `Deadline` for deadline penalties.
- Use `apt-get` for fresh-device package installation to avoid interactive CLI warnings in setup logs.
- Exclude pilots marked `<dropped>true</dropped>` from active-pilot lists while preserving their saved scores and uploads.
- Prepared AeroJudge Device App identity, package namespace, Maven coordinates,
  setup documentation, and release automation for the final AeroJudge
  repository.
- Fixed the local Docker image build path so the container runs the packaged
  app as `judge.jar`, matching device runtime behavior.
- Fixed release workflow handoff so non-release pushes do not create failed
  release runs.
