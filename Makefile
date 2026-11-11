STC := toolchain/stc/stc
WORKSPACE ?= testpack

.PHONY: watch stc

watch: stc
	@test -f "$(WORKSPACE)/.stc/overrides.json" || { echo "missing $(WORKSPACE)/.stc/overrides.json" >&2; exit 1; }
	$(STC) build --watch "$(WORKSPACE)"

stc:
	cd toolchain/stc && go build -o stc .
