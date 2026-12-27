# iOS client tasks. Run `make help` for a list.

DEVICE ?= iPhone 17
AUTH   ?= token
APP_ID := $(shell sed -n 's/^APP_ID *= *//p' Config/Shared.xcconfig Config/Local.xcconfig 2>/dev/null | tail -1)
APP    := build/xcode/Build/Products/Debug-iphonesimulator/AlarmPanel.app

# Use the newest installed Xcode if only the Command Line Tools are selected.
ifneq (,$(findstring CommandLineTools,$(shell xcode-select -p)))
export DEVELOPER_DIR ?= $(lastword $(sort $(wildcard /Applications/Xcode*.app)))/Contents/Developer
endif

XCODEBUILD = xcodebuild -project AlarmPanel.xcodeproj -scheme AlarmPanel \
	-derivedDataPath build/xcode -skipMacroValidation -quiet
SIMULATOR  = -destination 'platform=iOS Simulator,name=$(DEVICE)'
SWIFT_DIRS = App Widgets UITests DSCKit/Package.swift DSCKit/Sources DSCKit/Tests

.DEFAULT_GOAL := help

.PHONY: setup
setup: ## Install XcodeGen, and Xcode's components and iOS platform (see README.md)
	command -v xcodegen >/dev/null || brew install xcodegen
	xcodebuild -runFirstLaunch
	xcrun simctl list runtimes | grep -q '^iOS' || xcodebuild -downloadPlatform iOS

.PHONY: project
project: ## Generate AlarmPanel.xcodeproj from project.yml
	@xcodegen generate --quiet --use-cache --cache-path build/xcodegen.cache

.PHONY: build
build: project ## Build the app for the simulator
	$(XCODEBUILD) $(SIMULATOR) build

# Xcode 27 shows simulators in DeviceHub; earlier versions in Simulator.
.PHONY: boot
boot:
	@xcrun simctl boot '$(DEVICE)' 2>/dev/null || true
	@xcrun simctl bootstatus '$(DEVICE)' >/dev/null
	@open "$$(xcode-select -p)/../Applications/DeviceHub.app" 2>/dev/null || open -a Simulator

.PHONY: run
run: build boot ## Build and run in the simulator: make run DEVICE="iPad Pro 11-inch (M5)"
	xcrun simctl install '$(DEVICE)' $(APP)
	xcrun simctl launch --terminate-running-process '$(DEVICE)' $(APP_ID)

.PHONY: device
device: project ## Build, install and open on your iPhone or iPad: make device PHONE="name"
	@dev/device.sh "$(PHONE)"

# Launch values that only Debug builds read; see dev/backend.sh.
DEV_ENV_token = ALARM_URL=http://127.0.0.1:18080 ALARM_TOKEN=development-token
DEV_ENV_basic = ALARM_URL=http://127.0.0.1:18081/alarm ALARM_USER=dev ALARM_PASSWORD=development
DEV_ENV_both  = ALARM_URL=http://127.0.0.1:18082/alarm ALARM_USER=dev ALARM_PASSWORD=development \
	ALARM_TOKEN=development-token

.PHONY: dev
dev: backend build boot ## Run signed in to the backend: make dev AUTH=token|basic|both
	xcrun simctl install '$(DEVICE)' $(APP)
	$(addprefix SIMCTL_CHILD_,$(DEV_ENV_$(AUTH))) \
		xcrun simctl launch --terminate-running-process '$(DEVICE)' $(APP_ID)

.PHONY: backend
backend: ## Start the development backend: simulated panel, dscd and Basic-auth proxies
	@dev/backend.sh start

.PHONY: backend-stop
backend-stop: ## Stop the development backend
	@dev/backend.sh stop

.PHONY: backend-status
backend-status: ## Show the backend's processes, addresses and credentials
	@dev/backend.sh status

.PHONY: panel
panel: ## Send the simulated panel a command: make panel CMD="open 3" (try CMD=help)
	@dev/backend.sh panel $(CMD)

.PHONY: test
test: ## Run DSCKit's unit tests (on macOS, no simulator needed)
	swift test --package-path DSCKit

.PHONY: test-integration
test-integration: backend ## Run DSCKit's tests, including those against the backend
	DSC_INTEGRATION=1 swift test --package-path DSCKit

.PHONY: test-ui
test-ui: backend project ## Run the UI tests in the simulator
	rm -rf build/ui.xcresult
	$(XCODEBUILD) $(SIMULATOR) -resultBundlePath build/ui.xcresult \
		-parallel-testing-enabled YES -parallel-testing-worker-count 2 \
		-skip-testing:AlarmPanelUITests/FaceIDTests test

# Presents a matching face once a second for as long as the test runs.
.PHONY: test-faceid
test-faceid: project boot ## Test disarming with a remembered code and simulated Face ID
	xcrun simctl spawn '$(DEVICE)' notifyutil -s com.apple.BiometricKit.enrollmentChanged 1
	xcrun simctl spawn '$(DEVICE)' notifyutil -p com.apple.BiometricKit.enrollmentChanged
	@(while sleep 1; do xcrun simctl spawn '$(DEVICE)' notifyutil \
		-p com.apple.BiometricKit_Sim.pearl.match; done) & face=$$!; trap "kill $$face" EXIT; \
	$(XCODEBUILD) $(SIMULATOR) -only-testing:AlarmPanelUITests/FaceIDTests test

# Xcode updates the catalog as it builds; xcodebuild doesn't. The package is
# compiled separately because its strings aren't collected with the app's.
.PHONY: strings
strings: build ## Update the String Catalog from the source
	rm -rf build/strings && mkdir -p build/strings/data
	swift build --quiet --package-path DSCKit --scratch-path build/strings/package --target DSCKit \
		-Xswiftc -emit-localized-strings -Xswiftc -emit-localized-strings-path \
		-Xswiftc $(CURDIR)/build/strings/data
	find build/strings/data build/xcode/Build/Intermediates.noindex/AlarmPanel.build \
		-name '*.stringsdata' -not -path '*UITests*' \
		-exec xcrun xcstringstool sync App/Localizable.xcstrings --stringsdata {} +

.PHONY: fmt
fmt: ## Format all Swift source in place
	xcrun swift-format format --in-place --parallel --recursive $(SWIFT_DIRS)

.PHONY: fmt-check
fmt-check: ## Fail if any Swift source isn't formatted
	xcrun swift-format lint --strict --parallel --recursive $(SWIFT_DIRS)

.PHONY: check
check: fmt-check test project ## Check formatting, run unit tests, and build without warnings
	$(XCODEBUILD) $(SIMULATOR) SWIFT_TREAT_WARNINGS_AS_ERRORS=YES build

.PHONY: clean
clean: backend-stop ## Remove build output
	rm -rf build DSCKit/.build AlarmPanel.xcodeproj

.PHONY: help
help: ## List targets
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | \
		awk 'BEGIN {FS = ":.*## "}; {printf "  %-16s %s\n", $$1, $$2}'
