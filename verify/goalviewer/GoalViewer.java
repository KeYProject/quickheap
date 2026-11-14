import de.uka.ilkd.key.control.AbstractUserInterfaceControl;
import de.uka.ilkd.key.control.KeYEnvironment;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.Proof;
import de.uka.ilkd.key.scripts.ProofScriptEngine;
import de.uka.ilkd.key.speclang.Contract;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Headless open-goal viewer for theorem iteration (gap in the raw KeY CLI, see
 * docs/keY-interface-requirements.md R5). Loads a Java source dir or .key file,
 * runs KeY's automatic strategy on one (or all) contract(s), then reports how many
 * goals remain open, classifies them, and (optionally) prints full sequents.
 *
 * <p>Usage:
 * <pre>
 *   javac -cp "$KEY_CITOOL_JAR" GoalViewer.java
 *   java -Xmx3g -cp "$KEY_CITOOL_JAR:." GoalViewer &lt;src-dir|key-file&gt; [maxSteps] [nameFilter] [--full]
 * </pre>
 * Without {@code --full} each open goal gets one compact line (class + succedent head);
 * {@code --full} additionally prints the whole sequent for the first few goals.
 * Exit codes: 0 = all proofs closed; 1 = at least one open; 2 = no contract matched.
 */
public final class GoalViewer {
    private static final int MAX_FULL_SEQUENTS = 5;

    public static void main(String[] args) throws Exception {
        List<String> pos = new ArrayList<>();
        boolean full = false;
        String script = null;
        for (int k = 0; k < args.length; k++) {
            String a = args[k];
            if (a.equals("--full")) {
                full = true;
            } else if (a.equals("--script")) {
                script = args[++k];
            } else {
                pos.add(a);
            }
        }
        if (pos.isEmpty()) {
            System.err.println("usage: GoalViewer <java|key|dir> [maxSteps] [nameFilter] [--full] [--script <file>]");
            System.exit(2);
        }
        final String target = pos.get(0);
        final int maxSteps = pos.size() > 1 ? Integer.parseInt(pos.get(1)) : 100000;
        final String filter = pos.size() > 2 ? pos.get(2) : null;
        final String scriptFile = script;

        KeYEnvironment<?> env = KeYEnvironment.load(Paths.get(target));
        try {
            List<Contract> contracts = env.getProofContracts();
            if (contracts.isEmpty()) {
                System.err.println("no contracts found in " + target);
                System.exit(2);
            }
            int matched = 0;
            int openTotal = 0;
            for (Contract c : contracts) {
                if (filter != null && !c.getName().contains(filter)) {
                    continue;
                }
                matched++;
                System.out.println("== CONTRACT: " + c.getName());
                Proof p = env.createProof(c.createProofObl(env.getInitConfig()));
                p.getSettings().getStrategySettings().setMaxSteps(maxSteps);
                long t0 = System.currentTimeMillis();
                if (scriptFile != null) {
                    new ProofScriptEngine(p).execute(
                            (AbstractUserInterfaceControl) env.getUi(),
                            Paths.get(scriptFile));
                } else {
                    env.getProofControl().startAndWaitForAutoMode(p);
                }
                long t1 = System.currentTimeMillis();
                int nOpen = p.openGoals().size();
                System.out.println("   closed=" + p.closed() + "  runMs=" + (t1 - t0)
                        + "  openGoals=" + nOpen);
                if (nOpen > 0) {
                    printGoals(p.openGoals(), full);
                }
                openTotal += nOpen;
            }
            if (matched == 0) {
                System.err.println("no contract matched filter: " + filter);
                System.exit(2);
            }
            System.out.println("SUMMARY closed=" + (openTotal == 0) + " matched=" + matched + " openTotal=" + openTotal);
            System.exit(openTotal == 0 ? 0 : 1);
        } finally {
            env.dispose();
        }
    }

    private static void printGoals(Iterable<Goal> goals, boolean full) {
        TreeMap<String, Integer> classes = new TreeMap<>();
        int i = 0;
        for (Goal g : goals) {
            String seq = g.sequent().toString();
            String succ = succedent(seq);
            String cls = classify(succ);
            classes.merge(cls, 1, Integer::sum);
            if (full && i < MAX_FULL_SEQUENTS) {
                System.out.println("   GOAL #" + i + "  class=" + cls);
                System.out.println("     " + seq.replace("\n", "\n     "));
            } else {
                System.out.println("   GOAL #" + i + "  class=" + cls
                        + "  succLen=" + succ.length()
                        + "  succHead=" + head(succ, 140));
            }
            i++;
        }
        StringBuilder sb = new StringBuilder();
        for (var e : classes.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append(' ');
        }
        System.out.println("   GOAL-CLASSES: " + sb.toString().trim());
    }

    /** Text after the last {@code ==>} (the sequent's succedent list). */
    private static String succedent(String seq) {
        int idx = seq.lastIndexOf("==>");
        return idx < 0 ? seq : seq.substring(idx + 3);
    }

    private static String classify(String succ) {
        String s = succ.trim();
        if (s.isEmpty() || s.equals("[]") || s.startsWith("false")) {
            return "empty/contradiction";
        }
        if (s.contains("null")) {
            return "WD/null-case";
        }
        if (s.contains("<wd") || s.contains("wellDefined") || s.contains("wd(")) {
            return "WD";
        }
        if (s.contains("<{") || s.contains("<<origin(ensures")) {
            return "postcondition";
        }
        if (s.contains("leq(") || s.contains("geq(") || s.contains("lessThan(")
                || s.contains("greaterThan(") || s.contains("equals(")) {
            return "arith/eq";
        }
        return "other";
    }

    private static String head(String s, int n) {
        String t = s.replace('\n', ' ');
        return t.length() <= n ? t : t.substring(0, n) + "...";
    }
}
