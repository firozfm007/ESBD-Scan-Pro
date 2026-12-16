# ESBD Structura — Product Brief
**Brand:** ESolutionBD  
**Creator/Copyright:** © ESolutionBD By Firoz  
**Product category:** Construction planning and material estimation companion

> This document records the requested product direction. It does not represent a finished Android application or a verified structural-engineering calculator.

## Product direction
A construction-planning app inspired by common building-estimation workflows. The product name is **ESBD Structura** (not BuildMate).

## User requirements
- No account creation, sign-in, or login.
- Payments are collected manually by the owner; no in-app payment gateway or automated billing.
- Use the phone's existing internet connection when network access is needed. Do not request a special permission just to use ordinary internet connectivity.
- Prefer offline-first calculations and local storage; network-dependent features should degrade gracefully when offline.
- Branding must clearly identify **ESolutionBD** and **© ESolutionBD By Firoz** in the app/about screen, reports, and relevant UI.
- Prepare the project for Android APK publishing via GitHub.

## Planned modules
1. Project dashboard and saved estimates
2. Units and measurement preferences
3. Area, volume, concrete, brick, cement, sand, aggregate, and reinforcement quantity estimators
4. Foundation, column, beam, and slab quantity worksheets
5. Material price list and project cost estimate (user-editable rates)
6. 2D floor-plan workspace (phased implementation)
7. 3D visualization (phased implementation)
8. PDF estimate/report export with brand footer
9. Bengali and English UI

## Engineering and safety boundaries
- Clearly label outputs as preliminary quantity estimates.
- Do not claim BNBC compliance or structural safety without engineering-reviewed formulas, load cases, soil parameters, and validation.
- Structural member sizing and reinforcement design must be reviewed by a qualified civil/structural engineer.
- Show assumptions, units, formula references, and calculation breakdowns in reports.

## Architecture constraints
- Android-first.
- Offline-first; local calculations do not depend on API access.
- No login, user account, subscriptions, or in-app payment.
- No new runtime permission solely for ordinary network access. Use Android's standard INTERNET manifest permission only if network features are implemented; it is not a dangerous runtime permission.
- Build and release through GitHub Actions when a valid Android project and signing configuration are available.

## Release checklist
- Implement and validate each calculator against independently checked test cases.
- Add unit tests for formulae and edge cases.
- Verify Bengali rendering and PDF export on Android devices.
- Test airplane-mode behavior and low-memory devices.
- Add app icon, versioning, privacy disclosure, and release notes.
- Configure signing securely with GitHub Actions secrets; never commit keystore files or passwords.
- Publish APK only after successful build and device testing.
