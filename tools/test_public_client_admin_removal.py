"""Guard the public Coach client against reintroducing administration screens."""
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]


class PublicClientAdminRemovalTest(unittest.TestCase):
    def test_public_sponsor_panel_is_preserved(self):
        source = (ROOT / "app/src/main/java/com/example/ui/auth/AuthScreen.kt").read_text()
        self.assertIn("SponsorCpmPanelDialog", source)
        self.assertTrue((ROOT / "app/src/main/java/com/example/ui/components/SponsorCpmPanelDialog.kt").is_file())

    def test_profile_has_no_management_entry_points(self):
        source = (ROOT / "app/src/main/java/com/example/ui/auth/AuthScreen.kt").read_text()
        for forbidden in (
            "AdminDashboardDialog",
            "showAdminDashboard",
            "Panel de Administración",
            "ModeratorDashboardDialog",
        ):
            self.assertNotIn(forbidden, source)

    def test_management_composables_are_not_packaged_in_the_public_client(self):
        components = ROOT / "app/src/main/java/com/example/ui/components"
        removed = (
            "AdminDashboardDialog.kt",
            "AdminFeedbackPanel.kt",
            "AdminNoticeConfigDialog.kt",
            "AdminOverlayAccessDialog.kt",
            "AdminSupportReportsDialog.kt",
            "ModeratorDashboardDialog.kt",
            "UserManagementPanel.kt",
            "UserDetailManagementDialog.kt",
            "SavedDataRecordsDialog.kt",
            "AvatarGiftDialog.kt",
        )
        for filename in removed:
            self.assertFalse((components / filename).exists(), filename)

    def test_exclusive_management_services_are_not_shipped(self):
        data = ROOT / "app/src/main/java/com/example/data"
        removed = (
            "AdminPremiumRepository.kt",
            "AdminRoleRepository.kt",
            "DatabaseStatisticsRepository.kt",
            "DatabaseStatisticsWorker.kt",
            "SavedDataDeletion.kt",
        )
        for filename in removed:
            self.assertFalse((data / filename).exists(), filename)

        overlay_policy = (data / "OverlayAccessPolicy.kt").read_text()
        self.assertNotIn("suspend fun save(", overlay_policy)

    def test_public_notification_state_has_no_administration_destination(self):
        source = (ROOT / "app/src/main/java/com/example/data/PanelNotificationState.kt").read_text()
        self.assertNotIn("ADMINISTRATION", source)

        store = (ROOT / "app/src/main/java/com/example/data/PanelNotificationStore.kt").read_text()
        self.assertNotIn("NotificationPanel.SUPPORT", store)
        self.assertNotIn("OPEN_SUPPORT_PANEL", store)


if __name__ == "__main__":
    unittest.main()
