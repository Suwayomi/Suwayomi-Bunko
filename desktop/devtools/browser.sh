#!/usr/bin/env bash
printf '%s\n' "$1" >> "${BUNKO_SCRATCH:?}/opened.txt"
