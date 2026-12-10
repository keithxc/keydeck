package com.keithxc.keydeck.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.keithxc.keydeck.core.ViewportPolicy.*;

public class ViewportPolicyTest {
    private static Set<String> packages(String csv) {
        return new HashSet<>(Arrays.asList(csv.split(",")));
    }

    private static TaskKind app(String pkg) {
        return classify(pkg, pkg + ".MainActivity", "mActivityType=standard");
    }

    @Test public void homeAndRecentsRemainDistinctEvenWithSameLauncherPackage() {
        TaskKind home = classify("com.android.launcher3", ".Launcher", "mActivityType=home");
        TaskKind recents = classify("com.android.launcher3", ".RecentsActivity", "mActivityType=recents");
        assertEquals(TaskKind.HOME, home);
        assertEquals(TaskKind.RECENTS, recents);
        assertEquals(TaskAction.NONE, taskAction(true, home, false, false, false));
        assertEquals(TaskAction.NONE, taskAction(true, recents, false, false, false));
        assertFalse(hideDeck(true, false, false, false, false));
        assertTrue(hideDeck(true, true, false, false, false));
        assertEquals(OverlayMode.HIDDEN, overlayMode(true, true, false, recents, false, false, false));
        assertEquals(OverlayMode.DECK, overlayMode(true, true, false, home, false, false, true));
    }

    @Test public void allowlistedThirdPartyHomeLauncherHidesDeckWithoutResizingHomeTask() {
        TaskKind niagara = classify("bitpit.launcher", "bitpit.launcher.ui.HomeActivity", "mActivityType=home");
        assertEquals(TaskKind.HOME, niagara);
        assertTrue(isAllowlistedForeground(niagara, "bitpit.launcher", true));
        assertFalse(isAllowlistedForeground(TaskKind.HOME, "com.keithxc.keydeck", true));
        assertEquals(TaskAction.NONE, taskAction(true, niagara, false, false, true));
        assertTrue(hideDeck(true, false, false, false, true));
        assertEquals(OverlayMode.HIDDEN, overlayMode(true, true, false, niagara, false, true,
            KeyDeckConfig.isHardHiddenPackage("bitpit.launcher")));
    }

    @Test public void keyDeckHomeAndDashboardUseTheirActualActivityNames() {
        assertEquals(TaskKind.HOME, classify("com.keithxc.keydeck",
            "com.keithxc.keydeck.home.KeyDeckHomeActivity", "mActivityType=standard"));
        assertEquals(TaskKind.APP, classify("com.keithxc.keydeck",
            "com.keithxc.keydeck.ui.MainActivity", "mActivityType=home"));
        assertEquals(TaskKind.APP, classify("example.other", "example.home.KeyDeckHomeActivity", null));
    }

    @Test public void knownSystemDialogsRestoreFullscreenAndHideBothWindows() {
        String[] dialogs = {
            // NsdPicker lives in the connectivity resources package on AOSP/Google builds.
            "com.android.connectivity.resources", "com.google.android.connectivity.resources",
            "com.android.companiondevicemanager", "com.osp.app.signin", "com.sec.android.easyMover",
            "android", "com.android.settings", "com.android.intentresolver",
            "com.android.credentialmanager", "com.android.keychain", "com.android.stk",
            "com.android.stk2", "com.android.documentsui", "com.google.android.documentsui",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.camera2", "com.google.android.GoogleCamera", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.android.systemui", "com.android.incallui"
        };
        Set<String> defaults = packages(KeyDeckConfig.effectiveAllowlistCsv("", ""));
        for (String pkg : dialogs) {
            assertTrue(pkg, defaults.contains(pkg));
            assertTrue(pkg, KeyDeckConfig.isHardHiddenPackage(pkg));
            assertEquals(pkg, TaskAction.RESTORE_FULLSCREEN,
                taskAction(true, app(pkg), false, false, defaults.contains(pkg)));
            assertEquals(pkg, OverlayMode.HIDDEN,
                overlayMode(true, true, false, app(pkg), false, true,
                    KeyDeckConfig.isHardHiddenPackage(pkg)));
        }
        assertFalse(KeyDeckConfig.isHardHiddenPackage("example.camera"));
        assertFalse(KeyDeckConfig.isHardHiddenPackage(null));
    }

    @Test public void customAllowlistShowsPillAndRestoringItReturnsToDeck() {
        String pkg = "example.reader";
        KeyDeckConfig.AllowlistEdit added = KeyDeckConfig.toggleAllowlistCsv("", "", pkg);
        assertTrue(added.allowlisted);
        assertEquals(pkg, added.userAllowlist);
        assertTrue(packages(KeyDeckConfig.effectiveAllowlistCsv(added.userAllowlist,
            added.userForceDeck)).contains(pkg));
        assertEquals(TaskAction.RESTORE_FULLSCREEN, taskAction(true, app(pkg), false, false, true));
        assertEquals(OverlayMode.RESTORE_PILL, overlayMode(true, true, false, app(pkg), false,
            true, KeyDeckConfig.isHardHiddenPackage(pkg)));
        KeyDeckConfig.AllowlistEdit removed = KeyDeckConfig.toggleAllowlistCsv(
            added.userAllowlist, added.userForceDeck, pkg);
        assertFalse(removed.allowlisted);
        assertFalse(packages(KeyDeckConfig.effectiveAllowlistCsv(removed.userAllowlist,
            removed.userForceDeck)).contains(pkg));
        assertEquals(TaskAction.CONSTRAIN, taskAction(true, app(pkg), false, false, false));
        assertEquals(OverlayMode.DECK, overlayMode(true, true, false, app(pkg), false, false, false));
    }

    @Test public void forceDeckOverridesDefaultAndToggleRestoresDefault() {
        String pkg = "com.android.documentsui";
        KeyDeckConfig.AllowlistEdit forced = KeyDeckConfig.toggleAllowlistCsv("", "", " " + pkg + " ");
        assertFalse(forced.allowlisted);
        assertEquals(pkg, forced.userForceDeck);
        assertFalse(packages(KeyDeckConfig.effectiveAllowlistCsv(forced.userAllowlist,
            forced.userForceDeck)).contains(pkg));
        assertEquals(OverlayMode.DECK, overlayMode(true, true, false, app(pkg), false, false, true));
        KeyDeckConfig.AllowlistEdit restored = KeyDeckConfig.toggleAllowlistCsv(
            forced.userAllowlist, forced.userForceDeck, pkg);
        assertTrue(restored.allowlisted);
        assertEquals("", restored.userForceDeck);
        assertEquals("", restored.userAllowlist);
        assertTrue(packages(KeyDeckConfig.effectiveAllowlistCsv(restored.userAllowlist,
            restored.userForceDeck)).contains(pkg));
    }

    @Test public void csvNormalizesWhitespaceDeduplicatesAndForceWins() {
        Set<String> merged = packages(KeyDeckConfig.effectiveAllowlistCsv(
            " example.app,example.app,,other.app ", " example.app "));
        assertFalse(merged.contains("example.app"));
        assertTrue(merged.contains("other.app"));
        assertEquals(KeyDeckConfig.DEFAULT_ALLOWLIST_CSV, KeyDeckConfig.effectiveAllowlistCsv(null, null));
    }

    @Test public void manualFullscreenToggleThenRestoreProducesTransactionsAndPill() {
        ToggleDecision full = toggle(true, 0, TaskKind.APP, false, false, 81, -1);
        assertTrue(full.allowed);
        assertEquals(81, full.overrideTaskId);
        assertEquals(TaskAction.RESTORE_FULLSCREEN, full.action);
        assertEquals(OverlayMode.RESTORE_PILL,
            overlayMode(true, true, false, TaskKind.APP, true, false, false));
        ToggleDecision restored = toggle(true, 0, TaskKind.APP, false, false, 81, full.overrideTaskId);
        assertTrue(restored.allowed);
        assertEquals(-1, restored.overrideTaskId);
        assertEquals(TaskAction.CONSTRAIN, restored.action);
        assertEquals(OverlayMode.DECK,
            overlayMode(true, true, false, TaskKind.APP, false, false, false));
    }

    @Test public void taskChangeHomeRecentsAndPersistentAllowlistClearManualOverride() {
        assertEquals(81, retainOverride(81, 81, TaskKind.APP, false));
        assertEquals(-1, retainOverride(81, 82, TaskKind.APP, false));
        assertEquals(-1, retainOverride(81, 81, TaskKind.HOME, false));
        assertEquals(-1, retainOverride(81, 81, TaskKind.RECENTS, false));
        assertEquals(-1, retainOverride(81, 81, TaskKind.APP, true));
    }

    @Test public void rotationRestoresTaskAndPortraitReappliesBoundsUnlessManualFullscreen() {
        assertEquals(TaskAction.CONSTRAIN, taskAction(true, TaskKind.APP, false, false, false));
        assertEquals(TaskAction.RESTORE_FULLSCREEN, taskAction(true, TaskKind.APP, true, false, false));
        assertEquals(OverlayMode.HIDDEN, overlayMode(true, true, true, TaskKind.APP, false, false, false));
        assertEquals(TaskAction.CONSTRAIN, taskAction(true, TaskKind.APP, false, false, false));
        assertEquals(OverlayMode.DECK, overlayMode(true, true, false, TaskKind.APP, false, false, false));
        assertEquals(TaskAction.RESTORE_FULLSCREEN, taskAction(true, TaskKind.APP, false, true, false));
    }

    @Test public void uhidDetachesAndSoftImeEnablesForFullscreenAllowlistLandscapeAndDisable() {
        // Active portrait mode=6 app or Recents switch -> keep UHID attached, suppress soft IME
        assertTrue(shouldAttachUhid(true, true, false, false, false));
        assertFalse(showSoftImeWithHardKeyboard(true, true, false, false, false));
        // Allowlisted fullscreen app (Settings, DocumentsUI, MainActivity) -> detach UHID for native Gboard
        assertFalse(shouldAttachUhid(true, true, true, false, false));
        assertTrue(showSoftImeWithHardKeyboard(true, true, true, false, false));
        // Manual FULL override -> detach UHID so user can still type via native Gboard
        assertFalse(shouldAttachUhid(true, true, false, true, false));
        assertTrue(showSoftImeWithHardKeyboard(true, true, false, true, false));
        // Landscape -> detach UHID for landscape Gboard
        assertFalse(shouldAttachUhid(true, true, false, false, true));
        assertTrue(showSoftImeWithHardKeyboard(true, true, false, false, true));
        // Disabled or software-IME mode -> UHID detached, native IME enabled
        assertFalse(shouldAttachUhid(false, true, false, false, false));
        assertFalse(shouldAttachUhid(true, false, false, false, false));
        assertTrue(showSoftImeWithHardKeyboard(false, true, false, false, false));
    }

    @Test public void toggleRejectsHomeRecentsLandscapeAllowlistOtherDisplayAndDisabled() {
        assertFalse(toggle(true, 0, TaskKind.HOME, false, false, 4, -1).allowed);
        assertFalse(toggle(true, 0, TaskKind.RECENTS, false, false, 4, -1).allowed);
        assertFalse(toggle(true, 0, TaskKind.APP, true, false, 4, -1).allowed);
        assertFalse(toggle(true, 0, TaskKind.APP, false, true, 4, -1).allowed);
        assertFalse(toggle(true, 1, TaskKind.APP, false, false, 4, -1).allowed);
        assertFalse(toggle(false, 0, TaskKind.APP, false, false, 4, -1).allowed);
        assertEquals(TaskAction.NONE, taskAction(false, TaskKind.APP, false, false, false));
        assertFalse(hideDeck(false, true, true, true, true));
        assertEquals(OverlayMode.HIDDEN, overlayMode(false, true, false, TaskKind.APP, false, false, false));
        assertEquals(OverlayMode.HIDDEN, overlayMode(true, false, false, TaskKind.APP, false, false, false));
    }
}
