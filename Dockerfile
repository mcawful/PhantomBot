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

# Build container
FROM --platform=${BUILDPLATFORM} eclipse-temurin:25-jdk AS builder

ARG PROJECT_NAME=PhantomBot
ARG PROJECT_VERSION
ARG BASEDIR=/opt/${PROJECT_NAME}
ARG BUILDDIR=${BASEDIR}_build
ARG DATADIR=${BASEDIR}_data
ARG LIBDIR=${BASEDIR}_lib
ARG GRADLE_ARGS=
ARG TARGETARCH

RUN set -eux; \
    mkdir -p "${BUILDDIR}" "${DATADIR}"

COPY gradlew settings.gradle.kts build.gradle.kts "${BUILDDIR}/"
COPY gradle "${BUILDDIR}/gradle"
RUN set -eux; \
    cd "${BUILDDIR}"; \
    ./gradlew --no-daemon -Pisdocker=true ${GRADLE_ARGS} resolveDependencies

COPY . "${BUILDDIR}"

RUN set -eux; \
    cd "${BUILDDIR}"; \
    ./gradlew --no-daemon -Pisdocker=true ${GRADLE_ARGS} dist; \
    mv "./dist/${PROJECT_NAME}-${PROJECT_VERSION}/lib" "${LIBDIR}"

RUN set -eux; \
    cd "${BUILDDIR}/dist/${PROJECT_NAME}-${PROJECT_VERSION}/"; \
    case "${TARGETARCH:-}" in arm64) jre="java-runtime-arm64";; *) jre="java-runtime-linux";; esac; \
    ls | grep java-runtime | grep -vx "${jre}" | xargs --no-run-if-empty rm -rf; \
    ls | grep launch | grep -v launch-docker.sh | xargs --no-run-if-empty rm -rf; \
    ls | grep restartbot | grep -v restartbot-docker.sh | xargs --no-run-if-empty rm -rf; \
    cd "${BUILDDIR}/dist/${PROJECT_NAME}-${PROJECT_VERSION}/config/healthcheck/failurehooks"; \
    ls | grep restart | grep -v restart-docker-internal.py | xargs --no-run-if-empty rm -rf

RUN set -eux; \
    cd "${BUILDDIR}/dist/${PROJECT_NAME}-${PROJECT_VERSION}/"; \
    mkdir "${DATADIR}/scripts"; \
    mkdir "${DATADIR}/scripts/custom"; \
    mkdir "${DATADIR}/scripts/discord"; \
    mkdir "${DATADIR}/scripts/lang"; \
    mkdir "${DATADIR}/logs"; \
    mkdir -p "${DATADIR}/web/panel/pages" "${DATADIR}/web/panel/js/pages"; \
    mkdir -p "./web/panel/custom" "./web/panel/pages/custom" "./web/panel/js/pages/custom"; \
    mv "./addons" "${DATADIR}/"; \
    mv "./config" "${DATADIR}/"; \
    mv "./scripts/custom" "${DATADIR}/scripts/custom/"; \
    mv "./scripts/discord/custom" "${DATADIR}/scripts/discord/"; \
    mv "./scripts/lang/custom" "${DATADIR}/scripts/lang/"; \
    mv "./web/panel/custom" "${DATADIR}/web/panel/custom"; \
    mv "./web/panel/pages/custom" "${DATADIR}/web/panel/pages/custom"; \
    mv "./web/panel/js/pages/custom" "${DATADIR}/web/panel/js/pages/custom"

# Application container
FROM ubuntu:latest AS image

ARG PROJECT_NAME=PhantomBot
ARG PROJECT_VERSION
ARG BASEDIR=/opt/${PROJECT_NAME}
ARG BUILDDIR=${BASEDIR}_build
ARG DATADIR=${BASEDIR}_data
ARG LIBDIR=${BASEDIR}_lib

USER root

RUN set -eux;  \
    apt-get update; \
    apt-get install -y --no-install-recommends util-linux python3 python3-pip python3-venv; \
    apt-get clean; \
    rm -rf /var/lib/apt/lists/*; \
    apt-get purge -y --auto-remove -o APT::AutoRemove::RecommendsImportant=false

RUN set -eux; \
    userdel -r ubuntu; \
    groupadd -r phantombot -g 900; \
    useradd -u 901 -r -g phantombot -s /sbin/nologin -c "PhantomBot Daemon User" phantombot

RUN set -eux; \
    mkdir -p "${BASEDIR}" "${DATADIR}"; \
    chown phantombot:phantombot "${BASEDIR}"; \
    chown phantombot:phantombot "${DATADIR}"

ENV PATH="${BASEDIR}:$PATH"

# The libraries get their own layer, so an update that only changes the bot does not download them again
COPY --from=builder --chown=phantombot:phantombot "${LIBDIR}" "${BASEDIR}/lib"

COPY --from=builder "${DATADIR}/config/healthcheck/requirements.txt" "${DATADIR}/config/healthcheck/"

RUN set -eux;  \
    python3 -m venv /opt/python3/venv; \
    /opt/python3/venv/bin/pip install --no-cache-dir -r "${DATADIR}/config/healthcheck/requirements.txt"

COPY --from=builder "${DATADIR}/config/healthcheck/healthcheck.py" "${BASEDIR}/"

COPY --from=builder --chown=phantombot:phantombot "${DATADIR}/." "${DATADIR}/"

COPY --from=builder --chown=phantombot:phantombot "${BUILDDIR}/dist/${PROJECT_NAME}-${PROJECT_VERSION}/." "${BASEDIR}/"

RUN set -eux; \
    cd "${BASEDIR}"; \
    mkdir "${DATADIR}/dbbackup"; \
    mkdir "${DATADIR}/gameslist"; \
    ln -s "${DATADIR}/addons"; \
    ln -s "${DATADIR}/config"; \
    ln -s "${DATADIR}/dbbackup"; \
    ln -s "${DATADIR}/logs"; \
    ln -s "${DATADIR}/scripts/custom" "${BASEDIR}/scripts/custom"; \
    ln -s "${DATADIR}/scripts/discord" "${BASEDIR}/scripts/discord/custom"; \
    ln -s "${DATADIR}/scripts/lang" "${BASEDIR}/scripts/lang/custom"; \
    ln -s "${DATADIR}/web/panel/custom" "${BASEDIR}/web/panel/custom"; \
    ln -s "${DATADIR}/web/panel/pages/custom" "${BASEDIR}/web/panel/pages/custom"; \
    ln -s "${DATADIR}/web/panel/js/pages/custom" "${BASEDIR}/web/panel/js/pages/custom"; \
    touch "${DATADIR}/gameslist/gamesList.txt"; \
    ln -s "${DATADIR}/gameslist/gamesList.txt" "${BASEDIR}/web/panel/js/utils/gamesList.txt"; \
    touch "${DATADIR}/java.opt.custom"; \
    ln -s "${DATADIR}/java.opt.custom" "${BASEDIR}/java.opt.custom"; \
    chmod u+x "${BASEDIR}/restartbot-docker.sh"; \
    chmod u+x "${BASEDIR}/launch-docker.sh"; \
    chmod u+x "${BASEDIR}/docker-entrypoint.sh"; \
    chmod u+x "${BASEDIR}"/java-runtime-*/bin/*; \
    chmod u+x "${BASEDIR}"/java-runtime-*/lib/jspawnhelper

# Makes the ahead-of-time cache, which makes the bot start faster, from a training start of the bot. The stage is built on the
# image's own layers, since Java only uses a cache made from the same jars with the same timestamps. The settings, passwords and
# database of that start stay in this stage; only /cache reaches the image
FROM image AS cache

SHELL ["/bin/bash", "-c"]

# java.opt names the class data sharing archive, which Java does not accept together with the cache, so that line is left out;
# launch-docker.sh adds the option for the cache. If the training start makes no cache, the image gets the archive instead. Java
# ignores a missing one, so the image still works without either
RUN set -eux; \
    mkdir /cache; \
    cd "${BASEDIR}"; \
    get() { (exec 3<>/dev/tcp/127.0.0.1/25000; printf 'GET %s HTTP/1.0\r\nHost: localhost\r\n\r\n' "$1" >&3; timeout 30 cat <&3) 2>/dev/null | grep -aq '^HTTP/1.* 200 '; }; \
    grep -v 'SharedArchiveFile' java.opt > /cache/java.opt; \
    PHANTOMBOT_USEHTTPS=false timeout -k 600 900 ./java-runtime-*/bin/java @/cache/java.opt -XX:AOTCacheOutput=/cache/PhantomBot.aot \
        -jar PhantomBot.jar > /dev/null 2>&1 & \
    bot=$!; \
    until get /presence || ! kill -0 "${bot}"; do sleep 1; done; \
    for page in /panel/login/ /panel/vendors/jquery/jquery.min.js; do get "${page}" || true; done; \
    kill "${bot}" || true; \
    wait "${bot}" || true; \
    if [[ ! -s /cache/PhantomBot.aot ]]; then \
        rm -f /cache/*; \
        ./java-runtime-*/bin/java @java.opt -Xshare:dump -XX:SharedClassListFile=PhantomBot.classlist \
            -XX:SharedArchiveFile=/cache/PhantomBot.jsa -cp PhantomBot.jar > /dev/null || rm -f /cache/PhantomBot.jsa; \
    fi; \
    ls -l /cache

FROM image AS publish

COPY --from=cache --chown=phantombot:phantombot /cache/. "${BASEDIR}/"

VOLUME "${DATADIR}"

WORKDIR "${BASEDIR}"

HEALTHCHECK --interval=5m --timeout=1m --start-period=5m CMD /opt/python3/venv/bin/python /opt/PhantomBot/healthcheck.py --show-success --config-dir /opt/PhantomBot_data/config/ --hook-dir /opt/PhantomBot_data/config/healthcheck/

ENTRYPOINT ["docker-entrypoint.sh"]

EXPOSE 25000

CMD ["launch-docker.sh"]
