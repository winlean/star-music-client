"""The device check must follow the original app even when pidof reports dump helpers."""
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


if __name__ == "__main__":
    unittest.main()
