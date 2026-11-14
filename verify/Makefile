CITOOL_JAR=tools/key-citool-1.7.0/key-citool-1.7.0-all.jar
ENTRY=io.github.wadoon.keycitool.CheckerKt

.PHONY: run check list

run: check-tools
	cd .. && java -Xmx3g -cp $(CITOOL_JAR) $(ENTRY) --dry-run src/main/java

check: check-tools
	bash verify.sh

list: check-tools
	cd .. && java -Xmx3g -cp $(CITOOL_JAR) $(ENTRY) --dry-run src/main/java

check-tools:
	@test -f $(CITOOL_JAR) || (echo "ci-tool jar missing: $(CITOOL_JAR). See verify/README.md."; exit 1)
