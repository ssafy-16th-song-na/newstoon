#!/bin/sh
# Archived deployment instructions only. No live destination is configured.
printf '%s\n' 'Deployment disabled in the transfer copy.' >&2
exit 78

set -eu
set +x
case "$1" in backend|frontend) app=$1 ;; *) exit 2 ;; esac
dir="$CI_PROJECT_DIR/image"
mkdir "$dir"
if [ "$app" = backend ]; then
  gzip -dc release/backend.jar.gz > "$dir/app.jar"
  chmod 0444 "$dir/app.jar"
else
  tar -xzf release/frontend.tar.gz -C "$dir"
fi
cp "deploy/ci/$app.Dockerfile" "$dir/Dockerfile"
registry="${NEWSTOON_ECR_REGISTRY:?missing registry}"
image="$registry/newstoon-$app:$CI_COMMIT_SHA"
if [ "$CI_PIPELINE_SOURCE" = merge_request_event ]; then
  set -- --no-push
else
  test "$CI_PROJECT_PATH" = "${NEWSTOON_TRUSTED_PROJECT:?missing trusted project}"
  test "$CI_COMMIT_BRANCH" = main && test "$CI_COMMIT_REF_PROTECTED" = true || exit 1
  test "$CI_PIPELINE_SOURCE" = push
  test -n "$NEWSTOON_ID_TOKEN"
  umask 077
  export AWS_ROLE_ARN="${NEWSTOON_DEPLOY_ROLE_ARN:?missing role}"
  export AWS_WEB_IDENTITY_TOKEN_FILE=/kaniko/identity
  export AWS_REGION=ap-southeast-2 AWS_SDK_LOAD_CONFIG=true AWS_EC2_METADATA_DISABLED=true AWS_ECR_DISABLE_CACHE=true
  export AWS_ROLE_SESSION_NAME="news-$CI_PIPELINE_ID-$CI_JOB_ID"
  unset AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN AWS_PROFILE
  trap 'rm -f /kaniko/identity /kaniko/.docker/config.json' EXIT
  printf '%s' "$NEWSTOON_ID_TOKEN" > "$AWS_WEB_IDENTITY_TOKEN_FILE"
  unset NEWSTOON_ID_TOKEN
  printf '{"credHelpers":{"%s":"ecr-login"}}' "$registry" > /kaniko/.docker/config.json
  umask 022
  # ECR tags are immutable. A retry can only reuse the original commit tag.
  set -- --push-ignore-immutable-tag-errors
fi
/kaniko/executor --context "dir://$dir" --dockerfile "$dir/Dockerfile" \
  --destination "$image" --label "org.opencontainers.image.revision=$CI_COMMIT_SHA" \
  --ignore-path=/kaniko --image-download-retry=3 --push-retry=2 "$@"
