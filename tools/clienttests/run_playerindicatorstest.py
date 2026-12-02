#!/usr/bin/env python3
"""Headless test for the Player indicators plugin: who is drawn in which colour - yourself, friends,
clan chat, everyone else - by name tag, tile, minimap dot and menu row.

A real Client and PluginManager with only this plugin on, over a scene built by hand - see
MarkersTesting.java. Constructing a Client needs a display, so this runs under xvfb when there is
no DISPLAY; without either the run says it skipped instead of passing.

    python3 tools/clienttests/run_playerindicatorstest.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from markers_runner import run  # noqa: E402  (after the sys.path line, necessarily)

if __name__ == '__main__':
    sys.exit(run('run_playerindicatorstest', 'PlayerIndicatorsTest.java', 'jagex2.client.plugin.builtin.PlayerIndicatorsTest'))
