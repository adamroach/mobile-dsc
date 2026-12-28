# Android client tasks. Run `make help` for a list.

# Homebrew's JDKs aren't on the PATH.
ifeq (,$(JAVA_HOME))
export JAVA_HOME := $(firstword $(wildcard /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home \
	/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home))
endif

# Neither is Android's SDK.
export ANDROID_HOME ?= $(HOME)/Library/Android/sdk

GRADLE  = ./gradlew --quiet
BACKEND = ../ios/dev/backend.sh
ADB     = $(ANDROID_HOME)/platform-tools/adb
APP     = $(shell sed -n 's/^alarmpanel.applicationId=//p' local.properties 2>/dev/null)
APP_ID  = $(or $(APP),io.github.adamroach.alarmpanel)
APK     = app/build/outputs/apk/debug/app-debug.apk

# How `make dev` signs in: token, basic or both.
AUTH   ?= token
SIGN_IN_token = --es url http://127.0.0.1:18080 --es token development-token
SIGN_IN_basic = --es url http://127.0.0.1:18081/alarm --es user dev --es password development
SIGN_IN_both  = --es url http://127.0.0.1:18082/alarm --es user dev --es password development \
	--es token development-token

.DEFAULT_GOAL := help

.PHONY: setup
setup: ## Install the Android SDK packages and make two emulators (asks to accept Google's licenses)
	@dev/setup.sh

.PHONY: build
build: ## Build the debug app
	$(GRADLE) :app:assembleDebug

.PHONY: emulator
emulator: ## Start the newest emulator, unless a device is connected
	@dev/emulator.sh

.PHONY: run
run: build emulator ## Build, install and open the app on the connected device or emulator
	@$(ADB) install -r $(APK)
	@$(ADB) shell am start -n $(APP_ID)/io.github.adamroach.alarmpanel.MainActivity

.PHONY: dev
dev: backend run ## Run the app signed in to the backend: make dev AUTH=token|basic|both
	@for port in 18080 18081 18082; do $(ADB) reverse tcp:$$port tcp:$$port; done
	@$(ADB) shell am broadcast -n $(APP_ID)/io.github.adamroach.alarmpanel.DebugSetupReceiver $(SIGN_IN_$(AUTH))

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
	$(GRADLE) :panel:test :app:testDebugUnitTest

.PHONY: test-integration
test-integration: backend ## Run the client library's tests, including those against the backend
	DSC_INTEGRATION=1 $(GRADLE) :panel:test

.PHONY: test-ui
test-ui: backend emulator ## Run the app's tests on the connected device or emulator, which they sign out
	@for port in 18080 18081 18082; do $(ADB) reverse tcp:$$port tcp:$$port; done
	$(GRADLE) :app:connectedDebugAndroidTest

.PHONY: apk
apk: ## Build an APK to install on your own devices; see README.md about sideloading
	$(GRADLE) :app:assembleRelease -Palarmpanel.sideload
	@mkdir -p build && cp app/build/outputs/apk/release/app-release.apk build/alarm-panel.apk
	@echo "Built $(CURDIR)/build/alarm-panel.apk"

.PHONY: release
release: ## Build the app bundle for Google Play; see README.md about signing
	$(GRADLE) :app:bundleRelease
	@ls app/build/outputs/bundle/release/

.PHONY: fmt
fmt: ## Format all Kotlin source in place
	$(GRADLE) ktlintFormat

.PHONY: check
check: ## Check formatting, build without warnings (the release too), run Android lint and the unit tests
	$(GRADLE) ktlintCheck :panel:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug \
		:app:assembleDebugAndroidTest :app:assembleRelease

.PHONY: help
help: ## List targets
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | \
		awk 'BEGIN {FS = ":.*## "}; {printf "  %-16s %s\n", $$1, $$2}'
