#!/bin/sh
# Archived deployment instructions only. No live destination is configured.
printf '%s\n' 'Deployment disabled in the transfer copy.' >&2
exit 78

# Source inside a protected main job. Never echo the ID token or the CLI cache.
set -eu
set +x
test "$CI_PROJECT_PATH" = "${NEWSTOON_TRUSTED_PROJECT:?missing trusted project}"
test "$CI_COMMIT_BRANCH" = main
test "$CI_COMMIT_REF_PROTECTED" = true
test "$CI_PIPELINE_SOURCE" = push
test -n "$NEWSTOON_ID_TOKEN"
umask 077
export HOME="$(mktemp -d)"
trap 'rm -rf -- "$HOME"' EXIT
unset AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN AWS_PROFILE
export AWS_REGION=ap-southeast-2 AWS_DEFAULT_REGION=ap-southeast-2 AWS_PAGER="" AWS_EC2_METADATA_DISABLED=true
export AWS_ROLE_ARN="${NEWSTOON_DEPLOY_ROLE_ARN:?missing role}"
export AWS_ROLE_SESSION_NAME="news-$CI_PIPELINE_ID-$CI_JOB_ID"
export AWS_WEB_IDENTITY_TOKEN_FILE="$HOME/identity"
printf '%s' "$NEWSTOON_ID_TOKEN" > "$AWS_WEB_IDENTITY_TOKEN_FILE"
unset NEWSTOON_ID_TOKEN
test "$(aws sts get-caller-identity --query Account --output text)" = "${NEWSTOON_AWS_ACCOUNT:?missing account}"
echo 'NewsToon OIDC verified'
instance="${NEWSTOON_INSTANCE_ID:?missing instance}"
run_document() {
  doc=$1
  shift
  command_id=$(aws ssm send-command --document-name "$doc" --document-version 1 \
    --instance-ids "$instance" --timeout-seconds 90 --comment "NewsToon pipeline $CI_PIPELINE_ID" \
    "$@" --query Command.CommandId --output text)
  echo "$doc accepted: $command_id"
  attempts=0
  while [ "$attempts" -lt 180 ]; do
    sleep 5
    attempts=$((attempts+1))
    state=$(aws ssm get-command-invocation --command-id "$command_id" --instance-id "$instance" \
      --query StatusDetails --output text) || { [ "$attempts" -lt 4 ] && continue; return 1; }
    case "$state" in
      Pending|InProgress|'In Progress'|Delayed) continue ;;
      Success)
        aws ssm get-command-invocation --command-id "$command_id" --instance-id "$instance" \
          --query StandardOutputContent --output text
        return 0 ;;
      *) echo "SSM failed: $state" >&2; return 1 ;;
    esac
  done
  echo 'SSM polling timed out. Check invocation before retry.' >&2
  return 1
}
