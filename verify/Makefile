KEY_JAR=tools/key-3.0.0/key-3.0.0-exe.jar

.PHONY: run check

run:
	cd .. && java -jar $(KEY_JAR) verify/quickheap.key

check: check-tools
	bash verify.sh

check-tools:
	@test -f $(KEY_JAR) || (echo "KeY jar missing: $(KEY_JAR). See verify/README.md."; exit 1)
