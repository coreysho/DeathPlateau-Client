#!/usr/bin/env python3
"""Headless test for the RandomEvents plugin: tools/clienttests/RandomEventsTest.java, run by areas_runner.

Needs no network and no cache; checks the generated table against ../DeathPlateau-Content (or
DP_CONTENT) when it is there, and skips that part otherwise.

    python3 tools/clienttests/run_randomeventstest.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from areas_runner import run  # noqa: E402  (after the sys.path line, necessarily)

if __name__ == '__main__':
    sys.exit(run('run_randomeventstest', 'RandomEventsTest'))
