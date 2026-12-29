"""Device process and Compose UI report checks for Eclipse Oniro."""
import os
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import openharmony


class BootTest(unittest.TestCase):
    def test_ignores_padding_on_oniro_boot_flag(self):
        state = "aarch64\r\ntrue \r\n\nOsAccount info:\n    ID: 100\n\tisForeground: 1\n"
        self.assertTrue(openharmony.guest_ready(state))
        for invalid in (state.replace("true", "false"), state.replace("aarch64", "x86_64"),
                        state.replace("100", "101"), state.replace("isForeground: 1", "isForeground: 0")
                        + "ID: 101\nisForeground: 1"):
            self.assertFalse(openharmony.guest_ready(invalid))


class ProcessCheckTest(unittest.TestCase):
    def check_samples(self, *samples):
        with patch.object(openharmony, "shell", side_effect=samples), patch("time.sleep"):
            openharmony.require_original_process("3184")

    def test_keeps_tracking_original_pid(self):
        self.check_samples("3184")
        self.check_samples("3579 3184")
        self.check_samples("", "3184 3579")

    def test_rejects_exit_restart_and_invalid_output(self):
        for samples in [("", "", ""), ("43184",), ("", "3579"), ("[Fail] no target",)]:
            with self.subTest(samples=samples), self.assertRaises(RuntimeError):
                self.check_samples(*samples)


class MediaReportTest(unittest.TestCase):
    def test_requires_progress_commands_and_automatic_return_to_first_track(self):
        report = ("background\nscreen-off CloudBeta 1000->4000 locked=false\npaused\n"
                  "resumed\nnext CloudAlpha\nseeked\nauto-next CloudBeta\npassed")
        openharmony.check_media_report(report)
        openharmony.check_media_report(report.replace("false", "true"))
        for invalid in ("passed", report.replace("4000", "3999"), report.replace("paused\n", ""),
                        report.replace("CloudAlpha", "CloudBeta"), report.replace("locked=false", "")):
            with self.subTest(invalid=invalid), self.assertRaises(RuntimeError):
                openharmony.check_media_report(invalid)


class ComposeReportTest(unittest.TestCase):
    def run_flow(self, reports):
        with TemporaryDirectory() as tmp, patch.object(openharmony, "OUT", Path(tmp)), \
                patch.dict(os.environ, GITHUB_STEP_SUMMARY=str(Path(tmp) / "summary.md")), \
                patch.object(openharmony, "require_original_process"), patch("time.sleep"), \
                patch.object(openharmony, "check_background") as background, \
                patch.object(openharmony, "screenshot") as capture, \
                patch.object(openharmony, "shell", side_effect=reports):
            openharmony.check_flow("3184")
            background.assert_called_once_with("3184")
            return [call.args[0] for call in capture.call_args_list]

    def test_captures_each_screen_once_and_requires_all_ui_steps(self):
        steps = openharmony.STEPS
        library = "\n".join(steps[:3])
        reports = ["", library, "OK", library, "\n".join(steps[:4]), "OK",
                   "\n".join(steps[:8]), "OK", "\n".join(steps)]
        self.assertEqual(self.run_flow(reports), ["library", "more", "return"])

    def test_rejects_failed_skipped_restarted_and_unknown_steps(self):
        for reports in (["starting\nfailed missing node"], ["starting\npassed"], ["starting", ""],
                        ["starting\nupgrade-verified\nscreen-unknown"], ["starting\nupgrade-verified\nscreen-library", "permission denied"]):
            with self.subTest(reports=reports), self.assertRaises(RuntimeError):
                self.run_flow(reports)


if __name__ == "__main__":
    unittest.main()
