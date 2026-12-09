#!/bin/bash
cd "$(dirname "$0")"
source .venv/bin/activate
python -m piko
status=$?
echo
echo "piko exited ($status). Press Enter to close."
read
