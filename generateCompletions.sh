#!/usr/bin/env zsh

# Regenerates the completion scripts in cli/completions and the usage section of cli/README.md
./gradlew :cli:updateCliDocs
