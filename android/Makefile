# Android client tasks. Run `make help` for a list.

# Homebrew's JDKs aren't on the PATH.
ifeq (,$(JAVA_HOME))
export JAVA_HOME := $(firstword $(wildcard /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home \
	/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home))
endif

GRADLE  = ./gradlew --quiet
BACKEND = ../ios/dev/backend.sh

.DEFAULT_GOAL := help

.PHONY: backend
backend: ## Start the development backend: simulated panel, dscd and Basic-auth proxies
	@$(BACKEND) start

.PHONY: backend-stop
backend-stop: ## Stop the development backend
	@$(BACKEND) stop

.PHONY: backend-status
backend-status: ## Show the backend's processes, addresses and credentials
	@$(BACKEND) status

.PHONY: panel
panel: ## Send the simulated panel a command: make panel CMD="open 3" (try CMD=help)
	@$(BACKEND) panel $(CMD)

.PHONY: test
test: ## Run the unit tests (no emulator needed)
	$(GRADLE) :panel:test

.PHONY: test-integration
test-integration: backend ## Run the client library's tests, including those against the backend
	DSC_INTEGRATION=1 $(GRADLE) :panel:test

.PHONY: fmt
fmt: ## Format all Kotlin source in place
	$(GRADLE) ktlintFormat

.PHONY: check
check: ## Check formatting, build without warnings, and run the unit tests
	$(GRADLE) ktlintCheck :panel:test

.PHONY: help
help: ## List targets
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | \
		awk 'BEGIN {FS = ":.*## "}; {printf "  %-16s %s\n", $$1, $$2}'
