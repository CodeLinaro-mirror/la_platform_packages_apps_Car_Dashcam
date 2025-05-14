#!/bin/bash
#  Copyright (C) 2021 The Android Open Source Project
#
#  Licensed under the Apache License, Version 2.0 (the "License");
#  you may not use this file except in compliance with the License.
#  You may obtain a copy of the License at
#
#       http://www.apache.org/licenses/LICENSE-2.0
#
#  Unless required by applicable law or agreed to in writing, software
#  distributed under the License is distributed on an "AS IS" BASIS,
#  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
#  See the License for the specific language governing permissions and
#  limitations under the License.
# Run this script to regenerate the overlayable.xml file.
if [[ -z "$ANDROID_BUILD_TOP" ]]; then
  echo 'ANDROID_BUILD_TOP environment variable is empty; did you forget to run `lunch`?'
  exit 1
fi

# Move the pycache directly into out/
export PYTHONPYCACHEPREFIX=$ANDROID_BUILD_TOP/out/aaos-apps-gradle-build/__pycache__

PROJECT_TOP=$ANDROID_BUILD_TOP/packages/apps/Car/Dashcam
python3 $ANDROID_BUILD_TOP/packages/apps/Car/Dashcam/tools/rro/generate-overlayable.py \
    -n DashcamApp \
    -r $PROJECT_TOP/dashcam-app/res \
    -e $PROJECT_TOP/dashcam-app/res/values/overlayable.xml \
    -o $PROJECT_TOP/dashcam-app/res/values/overlayable.xml

python3 $ANDROID_BUILD_TOP/packages/apps/Car/Dashcam/tools/rro/generate-overlayable.py \
    -n DashcamService \
    -r $PROJECT_TOP/dashcam-service/res \
    -e $PROJECT_TOP/dashcam-service/res/values/overlayable.xml \
    -o $PROJECT_TOP/dashcam-service/res/values/overlayable.xml

python3 $ANDROID_BUILD_TOP/packages/apps/Car/Dashcam/tools/rro/generate-overlayable.py \
    -n DashcamManager \
    -r $PROJECT_TOP/dashcam-manager/res \
    -e $PROJECT_TOP/dashcam-manager/res/values/overlayable.xml \
    -o $PROJECT_TOP/dashcam-manager/res/values/overlayable.xml

PROJECT_TOP=$ANDROID_BUILD_TOP/packages/apps/Car/Dashcam
python $ANDROID_BUILD_TOP/packages/apps/Car/Dashcam/tools/rro/verify-overlayable.py \
    -r $PROJECT_TOP/dashcam-app/res \
    -e $PROJECT_TOP/dashcam-app/res/values/overlayable.xml \
    -o $PROJECT_TOP/dashcam-app/res/values/overlayable.xml
python $ANDROID_BUILD_TOP/packages/apps/Car/Dashcam/tools/rro/verify-overlayable.py \
    -r $PROJECT_TOP/dashcam-service/res \
    -e $PROJECT_TOP/dashcam-service/res/values/overlayable.xml \
    -o $PROJECT_TOP/dashcam-service/res/values/overlayable.xml
python $ANDROID_BUILD_TOP/packages/apps/Car/Dashcam/tools/rro/verify-overlayable.py \
    -r $PROJECT_TOP/dashcam-manager/res \
    -e $PROJECT_TOP/dashcam-manager/res/values/overlayable.xml \
    -o $PROJECT_TOP/dashcam-manager/res/values/overlayable.xml
