"""Device process and rendered navigation checks for Eclipse Oniro."""
import unittest
from unittest.mock import patch

import openharmony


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


class TabSelectionTest(unittest.TestCase):
    SCREEN = ("level\tleft\ttop\twidth\theight\ttext\n"
              "1\t0\t0\t720\t1280\t\n"
              "5\t10\t12\t70\t20\tLibrary\n"
              "5\t30\t490\t80\t20\tAccount\n")

    def test_uses_bottom_label_bounds_at_a_different_resolution(self):
        words, point = openharmony.read_screen(self.SCREEN + "5\t155\t1200\t50\t20\tLibrary\n", "library")
        self.assertEqual(point, (180, 1210))
        self.assertIn("account", words)

    def test_rejects_header_missing_and_duplicate_tabs(self):
        duplicate = "5\t180\t1210\t70\t20\tLibrary\n" * 2
        for screen in (self.SCREEN, self.SCREEN + duplicate):
            self.assertIsNone(openharmony.read_screen(screen, "library")[1])
        self.assertIsNone(openharmony.read_screen(self.SCREEN, "more")[1])


if __name__ == "__main__":
    unittest.main()
