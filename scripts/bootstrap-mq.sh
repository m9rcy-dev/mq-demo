#!/bin/zsh

set -euo pipefail

CONTAINER_NAME="${MQ_CONTAINER_NAME:-mq-demo-ibmmq}"
QMGR_NAME="${MQ_QMGR_NAME:-QM1}"
APP_USER="${MQ_APP_USER:-app}"
TOPIC_NAME="${MQ_TOPIC_NAME:-DEMO.TOPIC.EVENTS}"
TOPIC_STRING="${MQ_TOPIC_STRING:-demo.topic.events}"

echo "Bootstrapping IBM MQ objects in container ${CONTAINER_NAME}..."

until docker exec "${CONTAINER_NAME}" bash -lc "dspmq | grep -qi 'status(running)'"; do
  sleep 2
done

docker exec "${CONTAINER_NAME}" bash -lc "printf \"%s\n\" \
\"DEFINE TOPIC(${TOPIC_NAME}) TOPICSTR('${TOPIC_STRING}') REPLACE\" \
| runmqsc ${QMGR_NAME}"

docker exec "${CONTAINER_NAME}" bash -lc "setmqaut -m ${QMGR_NAME} -t qmgr -p ${APP_USER} +connect +inq"
docker exec "${CONTAINER_NAME}" bash -lc "setmqaut -m ${QMGR_NAME} -t topic -n '${TOPIC_NAME}' -p ${APP_USER} +pub +sub +resume +dsp"

echo "IBM MQ bootstrap complete."
