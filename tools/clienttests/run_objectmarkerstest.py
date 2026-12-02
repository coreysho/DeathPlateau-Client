#!/usr/bin/env python3
"""Headless test for the Object markers plugin: marking a loc by id and tile from the settings menu,
finding it again in the scene, and drawing its model's outline.

A real Client and PluginManager with only this plugin on, over a scene built by hand - see
MarkersTesting.java. Constructing a Client needs a display, so this runs under xvfb when there is
no DISPLAY; without either the run says it skipped instead of passing.

    python3 tools/clienttests/run_objectmarkerstest.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from markers_runner import run  # noqa: E402  (after the sys.path line, necessarily)

if __name__ == '__main__':
    sys.exit(run('run_objectmarkerstest', 'ObjectMarkersTest.java', 'jagex2.client.plugin.builtin.ObjectMarkersTest'))
