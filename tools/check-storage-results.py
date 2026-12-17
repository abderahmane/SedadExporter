#!/usr/bin/env python3
"""Reject incomplete instrumentation, even if the Gradle process exited zero."""
from pathlib import Path
import xml.etree.ElementTree as ET

EXPECTED = {
    'freshDatabaseCanOpenReadAndCheckSecurity',
    'hundredTransactionsDedupPersistenceReviewAndCsv',
    'existingVersionOneDataIsNotRecreatedOrDiscarded',
    'safeDiagnosticCodesDoNotExposeExceptionMessages',
    'corruptStorageIsNotDeletedAutomatically',
}


def assert_results(files):
    found = set()
    for path in files:
        for case in ET.parse(path).getroot().iter('testcase'):
            if not case.get('classname', '').endswith('.StoreTest'):
                continue
            name = case.get('name', '')
            if name not in EXPECTED:
                continue
            if any(case.find(tag) is not None for tag in ('failure', 'error', 'skipped')):
                raise SystemExit(f'FAIL: Android storage test did not pass: {name}')
            found.add(name)
    if found != EXPECTED:
        raise SystemExit(f'FAIL: storage tests missing: {sorted(EXPECTED - found)}')
    print(f'PASS: {len(found)} Android storage tests executed')


if __name__ == '__main__':
    assert_results(Path('app/build/outputs/androidTest-results/connected').rglob('TEST-*.xml'))
