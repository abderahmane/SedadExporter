#!/usr/bin/env python3
"""Unit-test the qualification gate. Fixtures are not Android test results."""
import importlib.util
import tempfile
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET


def load(filename):
    spec = importlib.util.spec_from_file_location(filename, Path(__file__).with_name(filename + '.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


results = load('check-storage-results')
ui = load('check-smoke-ui')


class GateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / 'TEST-fixture.xml'

    def report(self, names, status=None):
        root = ET.Element('testsuite')
        for name in names:
            child = ET.SubElement(root, 'testcase', classname='mr.sedad.exporter.StoreTest', name=name)
            if status is not None:
                ET.SubElement(child, status)
        ET.ElementTree(root).write(self.path)
        return [self.path]

    def test_all_pass(self):
        # This is a synthetic XML fixture, not a real instrumentation result.
        from contextlib import redirect_stdout
        from io import StringIO
        with redirect_stdout(StringIO()):
            results.assert_results(self.report(results.EXPECTED))

    def test_missing(self):
        with self.assertRaises(SystemExit):
            results.assert_results(self.report(list(results.EXPECTED)[:-1]))

    def test_none(self):
        with self.assertRaises(SystemExit):
            results.assert_results([])

    def test_failure_error_skip(self):
        for status in ('failure', 'error', 'skipped'):
            with self.subTest(status=status), self.assertRaises(SystemExit):
                results.assert_results(self.report(results.EXPECTED, status=status))

    def test_healthy_ui_fixture(self):
        root = ET.Element('hierarchy')
        ET.SubElement(root, 'node', package=ui.PACKAGE,
                      text='Stockage : opérationnel\nTransactions : 0')
        ui.assert_healthy(root)

    def test_unhealthy_ui_fixture(self):
        for text, package in [('Stockage indisponible', ui.PACKAGE),
                              ('Stockage : opérationnel\nTransactions : 0', 'other'),
                              ('Stockage : opérationnel\nTransactions : 5', ui.PACKAGE)]:
            with self.subTest(text=text, package=package):
                root = ET.Element('hierarchy')
                ET.SubElement(root, 'node', package=package, text=text)
                with self.assertRaises(RuntimeError):
                    ui.assert_healthy(root)

    def test_button_bounds(self):
        node = ET.Element('node', bounds='[10,20][100,60]')
        self.assertEqual(ui.bounds(node), [10,20,100,60])
        with self.assertRaises(RuntimeError):
            ui.bounds(ET.Element('node', bounds='[0,0][0,0]'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
