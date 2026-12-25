# Project Progress

> This file is the current, compact continuity checkpoint. Read it before starting work and verify its recorded branch/commit against GitHub HEAD. Keep the newest state here and append one short entry to the change log after each meaningful task.

## Current State

- **Updated:** 2026-12-26 UTC
- **Branch:** `rework`
- **Baseline:** upstream `main` snapshot, commit `9c83b6de5915dcdeb66926e93a4a56e4b05b62d0`
- **Current implementation:** Not started on this branch.
- **Status:** BASELINE VERIFIED / SCOPE SET / SOURCE AUDIT PENDING

## Goal

Produce a small, reliable LSPosed/Vector module focused on the portrait Quick Settings grid for the target One UI 8.5 SystemUI build.

Required behavior:
- Selectable portrait grid width from 4 through 8 columns.
- Correct tile geometry and visible resize affordances, with resize validation matching the selected width.
- Tiles in columns 5–8 remain present through rendering, editing, saving, and reloading.
- Samsung's native edit flow, including the available-tiles page and add/remove operations, continues to work.
- Tile identities, positions, and spans remain consistent after leaving/re-entering edit mode and restarting SystemUI.
- Leave unrelated landscape behavior unchanged.

## Scope Control

Keep only code, resources, dependencies, settings, and documentation needed for this goal or for essential safety and compatibility.

Explicitly exclude unrelated tablet features: dual shade, notification-card modifications, two-column notifications, blur features, tablet/landscape grid adaptation, UI scaling, and their preview/settings UI.

Do not redesign the settings application. Keep only a minimal, low-maintenance control for the selected portrait column count and any essential status/restart action. Spend implementation effort on SystemUI behavior, not app appearance.

Do not replace Samsung's native tile store, editor, add/remove logic, persistence, or rollback with competing implementations. Hook only the verified paths necessary to extend portrait geometry and resize behavior.

## Test and Release Gate

Before pushing a functional change:
1. Run local host-side tests for the production logic that can be compiled without Android.
2. Run a lightweight QS state/geometry simulation using target-specific fixtures and known failure cases.
3. Check tile identity conservation, columns 5–8, resize affordance/constraints, available-tile add/remove, save/reload, and special-item handling where applicable.
4. Run static checks for hook names, signatures, field types, scope, permissions, and privacy constraints.
5. Run the Android Gradle build/unit tests through an available local or GitHub Actions environment.
6. Report each result separately. A host simulation or successful build is not a device test.
7. Keep actual SystemUI/LSPosed runtime verification as the final compatibility gate.

Tests must exercise production logic where possible; avoid a disconnected mock implementation that can pass while module code fails. Use explicit test doubles only for Samsung framework/SystemUI behavior that cannot run on the host.

## Privacy and Documentation

- Public documentation must not identify the owner's phone model, personal account, network, or other personal details.
- Generalize compatibility wording to the relevant One UI/SystemUI target. Preserve necessary exact DEX contracts without publishing personal diagnostics.
- Keep device-specific continuity and raw Vector logs outside public documentation and releases.
- No analytics, telemetry, advertising, tracking, remote crash reporting, or network access unless a future requirement explicitly justifies it.
- Do not collect, persist, or transmit notification content.
- Keep permissions and stored preferences to the minimum necessary; explain any exception before adding it.

## Progress Update Rule

After each meaningful task, update this file with:
- UTC update date;
- branch and current HEAD commit;
- status and phase;
- completed work;
- tests actually run and their results;
- remaining work and the exact next action.

Before relying on this file, compare its recorded HEAD with the current branch HEAD. If they differ, inspect the newer commits and update this checkpoint before continuing. Never mark proposed, simulated, built, or statically checked work as device-tested.

## Change Log

### 2026-12-26 — Initial baseline and scope
- Confirmed `rework` is identical to the upstream `main` snapshot at `9c83b6de5915dcdeb66926e93a4a56e4b05b62d0`.
- Preserved the existing One UI 8.5 implementation on its separate branch as historical reference; it is not copied wholesale into this clean start.
- Recorded the target behavior, exclusions, privacy rules, test gate, and incremental update requirement.
- Tests: repository ancestry and source tree inspected; no implementation/build/device tests run.
- Next action: audit the upstream source's dependency graph and retain only the minimal module foundation before implementing the One UI 8.5 QS behavior.
