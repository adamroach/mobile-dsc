# iOS client tasks. Run `make help` for a list.

.DEFAULT_GOAL := help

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

.PHONY: clean
clean: backend-stop ## Remove build output
	rm -rf build DSCKit/.build

.PHONY: help
help: ## List targets
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | \
		awk 'BEGIN {FS = ":.*## "}; {printf "  %-16s %s\n", $$1, $$2}'
