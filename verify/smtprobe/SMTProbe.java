import de.uka.ilkd.key.control.KeYEnvironment;
import de.uka.ilkd.key.proof.Goal;
import de.uka.ilkd.key.proof.Proof;
import de.uka.ilkd.key.settings.DefaultSMTSettings;
import de.uka.ilkd.key.settings.ProofIndependentSettings;
import de.uka.ilkd.key.settings.ProofIndependentSMTSettings;
import de.uka.ilkd.key.smt.SMTProblem;
import de.uka.ilkd.key.smt.SMTSolverResult;
import de.uka.ilkd.key.smt.SolverLauncher;
import de.uka.ilkd.key.smt.solvertypes.SolverType;
import de.uka.ilkd.key.smt.solvertypes.SolverTypes;
import de.uka.ilkd.key.speclang.Contract;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Diagnostic probe: after auto-mode, hand each remaining open goal to the bundled
 * KeY SMT stack (Z3 only) and print the raw solver verdicts/messages. Used to find
 * out whether the residual WD/arithmetic goals are rejected by the translation,
 * answered "unknown", or answered "invalid" (a soundness signal).
 *
 * Usage: SMTProbe <key|dir> [nameFilter] [maxGoals]
 */
public final class SMTProbe {
    public static void main(String[] args) throws Exception {
        String target = args[0];
        String filter = args.length > 1 ? args[1] : null;
        int maxGoals = args.length > 2 ? Integer.parseInt(args[2]) : 4;

        KeYEnvironment<?> env = KeYEnvironment.load(Paths.get(target));
        try {
            List<SolverType> z3 = new ArrayList<>();
            for (SolverType t : SolverTypes.getSolverTypes()) {
                if ("z3".equalsIgnoreCase(t.getSolverCommand())) {
                    z3.add(t);
                    System.out.println("solverType=" + t.getName()
                            + " command=" + t.getSolverCommand()
                            + " installed=" + t.isInstalled(true)
                            + " supported=" + t.isSupportedVersion());
                }
            }
            if (z3.isEmpty()) {
                System.out.println("no z3 solver type registered");
            }
            for (Contract c : env.getProofContracts()) {
                if (filter != null && !c.getName().contains(filter)) {
                    continue;
                }
                System.out.println("== " + c.getName());
                Proof p = env.createProof(c.createProofObl(env.getInitConfig()));
                p.getSettings().getStrategySettings().setMaxSteps(100000);
                env.getProofControl().startAndWaitForAutoMode(p);
                System.out.println("  closed=" + p.closed() + " openGoals=" + p.openGoals().size());
                int i = 0;
                for (Goal g : p.openGoals()) {
                    if (i >= maxGoals) break;
                    String seq = g.sequent().toString();
                    int k = seq.lastIndexOf("==>");
                    String succ = k < 0 ? seq : seq.substring(k + 3);
                    System.out.println("  -- goal " + i + " succHead="
                            + succ.replace('\n', ' ').substring(0, Math.min(220, succ.length())));
                    if (z3.isEmpty()) { i++; continue; }
                    SMTProblem problem = new SMTProblem(g);
                    ProofIndependentSMTSettings pi =
                            ProofIndependentSettings.DEFAULT_INSTANCE.getSMTSettings();
                    DefaultSMTSettings settings = new DefaultSMTSettings(
                            p.getSettings().getSMTSettings(),
                            pi,
                            p.getSettings().getNewSMTSettings(),
                            p);
                    SolverLauncher launcher = new SolverLauncher(settings);
                    List<SMTProblem> problems = new ArrayList<>();
                    problems.add(problem);
                    try {
                        launcher.launch(z3, problems, p.getServices());
                    } catch (Throwable e) {
                        System.out.println("     launch-exception: " + e);
                    }
                    SMTSolverResult res = problem.getFinalResult();
                    System.out.println("     result=" + res + " isValid=" + res.isValid());
                    i++;
                }
            }
        } finally {
            env.dispose();
        }
    }
}
