#!/bin/bash

find ./aidl -name "*.aidl" | xargs -n 1 aidl --lang=java --include=./aidl --out=./src