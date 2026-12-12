#!/bin/bash
#
# Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <http://www.gnu.org/licenses/>.
#

# This script is designed for use on the Ubuntu runners of GitHub Actions

# The workflow names the folder in FOLDER: java-runtime-linux or java-runtime-arm64
FOLDER=${FOLDER:-java-runtime-linux}

rm -rfv ../resources/${FOLDER}
mkdir -p ../resources
${JDK}/bin/jlink --no-header-files --no-man-pages --compress=zip-6 --strip-debug --add-modules java.base,java.compiler,java.desktop,java.management,java.sql,java.naming,jdk.crypto.cryptoki,jdk.jdwp.agent,jdk.management.agent,jdk.management,jdk.management.jfr,java.instrument,jdk.unsupported,jdk.zipfs,java.scripting,jdk.dynalink --output ../resources/${FOLDER}
../resources/${FOLDER}/bin/java --version
