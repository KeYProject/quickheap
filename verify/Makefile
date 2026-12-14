# Thin wrapper around the real KeY gate. The gate is verify/verify.sh; this
# Makefile only makes it convenient from any working directory.
#
#   make check   prove every contract in verify/contracts.list (honest gate)
#   make test    run the JUnit suite
#
# The old citool-based `run`/`list` targets are gone: key-citool is not present
# in this repository. Use key-cli directly for listing (see verify/README.md).

VERIFY_DIR := $(dir $(abspath $(lastword $(MAKEFILE_LIST))))
ROOT := $(VERIFY_DIR)..

.PHONY: check test

check:
	cd "$(ROOT)" && bash verify/verify.sh

test:
	cd "$(ROOT)" && ./gradlew test
