#!/usr/bin/env python3
"""Diffs every preference key in res/xml/settings_*.xml against the tutorial steps."""
import re, glob, sys, os
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main')
keys = set()
for f in glob.glob(os.path.join(root, 'res', 'xml', 'settings_*.xml')):
    keys |= set(re.findall(r'android:key="([^"]+)"', open(f, encoding='utf-8').read()))
src = open(os.path.join(root, 'java', 'org', 'akanework', 'gramophone', 'ui', 'P3xTourSteps.kt'), encoding='utf-8').read()
body = src.split('// STEPS-BEGIN')[1].split('// STEPS-END')[0]
used = set(re.findall(r'"([A-Za-z0-9_]+)"', body))
missing = sorted(keys - used)
print(len(keys), 'preference keys,', len(used & keys), 'covered')
if missing:
    print('MISSING a tutorial step:', ', '.join(missing)); sys.exit(1)
print('OK: every key has a step')
