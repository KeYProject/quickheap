import de.uka.ilkd.key.control.KeYEnvironment;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.Proof;
import de.uka.ilkd.key.speclang.Contract;

import java.nio.file.Paths;
import java.util.List;

/**
 * Headless open-goal viewer for theorem iteration (gap in the raw KeY CLI, see
 * docs/keY-interface-requirements.md R5). Loads a Java source dir or .key file,
 * runs KeY's automatic strategy on one (or all) contract(s), then prints how many
 * goals remain open and the first N sequents, so an agent or engineer can see what
 * the strategy could not close.
 *
 * <p>Usage:
 * <pre>
 *   javac -cp "$KEY_CITOOL_JAR" GoalViewer.java
 *   java -Xmx3g -cp "$KEY_CITOOL_JAR:." GoalViewer &lt;src-dir&gt; [maxSteps] [contract-name-substring]
 * </pre>
 * Exit codes: 0 = all proven closed; 1 = at least one proof open (goals printed);
 * 2 = no contract matched the filter.
 */
public final class GoalViewer {
    private static final int MAX_GOALS_PRINTED = 25;

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: GoalViewer <java|key|dir> [maxSteps] [nameFilter]");
            System.exit(2);
        }
        final String target = args[0];
        final int maxSteps = args.length > 1 ? Integer.parseInt(args[1]) : 100000;
        final String filter = args.length > 2 ? args[2] : null;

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
                env.getProofControl().startAndWaitForAutoMode(p);
                long t1 = System.currentTimeMillis();
                int nOpen = p.openGoals().size();
                System.out.println("   closed=" + p.closed() + "  autoMs=" + (t1 - t0)
                        + "  openGoals=" + nOpen);
                int printed = 0;
                for (Goal g : p.openGoals()) {
                    if (printed >= MAX_GOALS_PRINTED) {
                        System.out.println("   ... (" + (nOpen - MAX_GOALS_PRINTED) + " more goals)");
                        break;
                    }
                    System.out.println("   GOAL #" + printed);
                    System.out.println("     " + g.sequent().toString().replace("\n", "\n     "));
                    printed++;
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
}
