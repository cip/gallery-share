from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import tempfile
import unittest

from update_preview import LIMIT, reserve


class PreviewTest(unittest.TestCase):
    def test_reservations_survive_concurrency_gaps_and_higher_installed_codes(self):
        with tempfile.TemporaryDirectory() as directory:
            counter = Path(directory) / "version"
            counter.write_text("1")
            with ThreadPoolExecutor(4) as executor:
                codes = list(executor.map(lambda _: reserve(counter, 3), range(12)))
            self.assertEqual(sorted(codes), list(range(4, 16)))
            self.assertEqual(reserve(counter, 3), 16)

    def test_unknown_or_exhausted_state_blocks_build(self):
        with tempfile.TemporaryDirectory() as directory:
            counter = Path(directory) / "version"
            with self.assertRaises(FileNotFoundError):
                reserve(counter, 1)
            for value in ["", "0", "-1", "broken", str(LIMIT)]:
                counter.write_text(value)
                with self.assertRaises(SystemExit):
                    reserve(counter, 1)
