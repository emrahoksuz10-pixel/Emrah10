#!/bin/sh
# Minimal wrapper launcher; CI uses the Gradle setup action.
exec gradle "$@"
