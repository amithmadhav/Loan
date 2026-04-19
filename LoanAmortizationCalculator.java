import java.io.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Loan Amortization Calculator
 *
 * Features:
 *  - Standard / extra-monthly / lump-sum amortization schedules
 *  - Early-payoff savings summary
 *  - Saves each payer's loan record to loan_records.txt
 *  - Background payment-reminder thread: fires once on the user-chosen
 *    day-of-month and time for every session (daemon thread, pure Java SE)
 */
public class LoanAmortizationCalculator {

    static final String RECORDS_FILE = "loan_records.txt";
    static ScheduledExecutorService reminderScheduler;

    // =========================================================================
    // MAIN
    // =========================================================================
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        System.out.println("========================================");
        System.out.println("     LOAN AMORTIZATION CALCULATOR       ");
        System.out.println("========================================");

        String payerName  = getPayerName(scanner);
        double principal  = getLoanAmount(scanner);
        double annualRate = getInterestRate(scanner);
        int    years      = getLoanTerm(scanner);

        double monthlyPayment = calculateMonthlyPayment(principal, annualRate, years);
        double totalPayment   = calculateTotalPayment(monthlyPayment, years);
        double totalInterest  = calculateTotalInterest(totalPayment, principal);

        printSummary(principal, annualRate, years, monthlyPayment, totalPayment, totalInterest);

        // ── Reminder setup ───────────────────────────────────────────────────
        int    reminderDay  = getReminderDay(scanner);
        String reminderTime = getReminderTime(scanner);
        setupReminder(payerName, monthlyPayment, reminderDay, reminderTime);

        // ── Save record to file ──────────────────────────────────────────────
        savePayerRecord(payerName, principal, annualRate, years,
                        monthlyPayment, totalInterest, reminderDay, reminderTime);

        // ── Early payoff menu ────────────────────────────────────────────────
        System.out.println("\n========================================");
        System.out.println("        EARLY PAYOFF OPTIONS            ");
        System.out.println("========================================");
        System.out.println("  1. No early payoff (standard schedule)");
        System.out.println("  2. Extra monthly payment");
        System.out.println("  3. One-time lump-sum payment");
        System.out.print("Choose an option (1-3): ");

        int choice = 0;
        while (choice < 1 || choice > 3) {
            if (scanner.hasNextInt()) {
                choice = scanner.nextInt();
                if (choice < 1 || choice > 3)
                    System.out.print("Please enter 1, 2, or 3: ");
            } else {
                System.out.print("Invalid input. Enter 1, 2, or 3: ");
                scanner.next();
            }
        }

        switch (choice) {
            case 1:
                printScheduleStandard(principal, annualRate, years, monthlyPayment);
                break;
            case 2:
                double extra = getExtraMonthlyPayment(scanner);
                printScheduleExtraMonthly(principal, annualRate, years,
                        monthlyPayment, extra, totalInterest);
                break;
            case 3:
                double lumpSum   = getLumpSumAmount(scanner);
                int    lumpMonth = getLumpSumMonth(scanner, years);
                printScheduleLumpSum(principal, annualRate, years,
                        monthlyPayment, lumpSum, lumpMonth, totalInterest);
                break;
        }

        System.out.println("\n[Reminder service is running. Press ENTER to exit.]");
        try { System.in.read(); } catch (IOException ignored) {}

        reminderScheduler.shutdownNow();
        scanner.close();
    }

    // =========================================================================
    // INPUT HELPERS
    // =========================================================================

    static String getPayerName(Scanner scanner) {
        scanner.nextLine();
        while (true) {
            System.out.print("\nEnter payer name: ");
            String name = scanner.nextLine().trim();
            if (!name.isEmpty()) return name;
            System.out.println("Name cannot be empty.");
        }
    }

    static double getLoanAmount(Scanner scanner) {
        while (true) {
            System.out.print("\nEnter loan amount: $");
            if (scanner.hasNextDouble()) {
                double v = scanner.nextDouble();
                if (v > 0) return v;
                System.out.println("Amount must be greater than zero.");
            } else { System.out.println("Invalid input. Please enter a numeric value."); scanner.next(); }
        }
    }

    static double getInterestRate(Scanner scanner) {
        while (true) {
            System.out.print("Enter annual interest rate (%): ");
            if (scanner.hasNextDouble()) {
                double v = scanner.nextDouble();
                if (v >= 0) return v;
                System.out.println("Rate cannot be negative.");
            } else { System.out.println("Invalid input. Please enter a numeric value."); scanner.next(); }
        }
    }

    static int getLoanTerm(Scanner scanner) {
        while (true) {
            System.out.print("Enter loan term (years): ");
            if (scanner.hasNextInt()) {
                int v = scanner.nextInt();
                if (v > 0) return v;
                System.out.println("Years must be greater than zero.");
            } else { System.out.println("Invalid input. Please enter a whole number."); scanner.next(); }
        }
    }

    static double getExtraMonthlyPayment(Scanner scanner) {
        while (true) {
            System.out.print("Extra amount to pay each month: $");
            if (scanner.hasNextDouble()) {
                double v = scanner.nextDouble();
                if (v > 0) return v;
                System.out.println("Extra payment must be greater than zero.");
            } else { System.out.println("Invalid input. Please enter a numeric value."); scanner.next(); }
        }
    }

    static double getLumpSumAmount(Scanner scanner) {
        while (true) {
            System.out.print("Lump-sum amount to pay: $");
            if (scanner.hasNextDouble()) {
                double v = scanner.nextDouble();
                if (v > 0) return v;
                System.out.println("Amount must be greater than zero.");
            } else { System.out.println("Invalid input. Please enter a numeric value."); scanner.next(); }
        }
    }

    static int getLumpSumMonth(Scanner scanner, int years) {
        int max = years * 12;
        while (true) {
            System.out.printf("At which month will you make the lump-sum payment? (1-%d): ", max);
            if (scanner.hasNextInt()) {
                int v = scanner.nextInt();
                if (v >= 1 && v <= max) return v;
                System.out.printf("Month must be between 1 and %d.%n", max);
            } else { System.out.println("Invalid input. Please enter a whole number."); scanner.next(); }
        }
    }

    /** Day of month (1-28) on which the payment reminder fires each month. */
    static int getReminderDay(Scanner scanner) {
        while (true) {
            System.out.print("\nWhich day of the month is your payment due? (1-28): ");
            if (scanner.hasNextInt()) {
                int v = scanner.nextInt();
                if (v >= 1 && v <= 28) return v;
                System.out.println("Please enter a day between 1 and 28.");
            } else { System.out.println("Invalid input. Please enter a whole number."); scanner.next(); }
        }
    }

    /** Time-of-day (24-hour HH:mm) at which the reminder fires. */
    static String getReminderTime(Scanner scanner) {
        scanner.nextLine();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        while (true) {
            System.out.print("Reminder time (24-hour HH:mm, e.g. 09:00): ");
            String input = scanner.nextLine().trim();
            try {
                LocalTime.parse(input, fmt);
                return input;
            } catch (DateTimeParseException e) {
                System.out.println("Invalid format. Please use HH:mm (e.g. 09:00).");
            }
        }
    }

    // =========================================================================
    // SAVE PAYER RECORD
    // =========================================================================

    /**
     * Appends a structured block to loan_records.txt every time a new payer
     * session runs. The file is created automatically if it does not exist.
     * Each block is human-readable and separated by a blank line so the file
     * stays easy to search and audit.
     */
    static void savePayerRecord(String name, double principal, double annualRate,
                                int years, double monthlyPayment, double totalInterest,
                                int reminderDay, String reminderTime) {
        String ts = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(RECORDS_FILE, true))) {
            bw.write("========================================"); bw.newLine();
            bw.write("  LOAN RECORD");                          bw.newLine();
            bw.write("========================================"); bw.newLine();
            bw.write(String.format("  Recorded at      : %s%n", ts));
            bw.write(String.format("  Payer Name       : %s%n", name));
            bw.write(String.format("  Loan Amount      : $%,.2f%n", principal));
            bw.write(String.format("  Annual Rate      : %.2f%%%n", annualRate));
            bw.write(String.format("  Term             : %d years (%d months)%n",
                    years, years * 12));
            bw.write(String.format("  Monthly Payment  : $%,.2f%n", monthlyPayment));
            bw.write(String.format("  Total Interest   : $%,.2f%n", totalInterest));
            bw.write(String.format("  Reminder Day     : day %d of each month%n", reminderDay));
            bw.write(String.format("  Reminder Time    : %s%n", reminderTime));
            bw.write("----------------------------------------"); bw.newLine();
            bw.newLine();
            System.out.printf("%n[Record saved -> %s]%n", RECORDS_FILE);
        } catch (IOException e) {
            System.out.println("[Warning] Could not save record: " + e.getMessage());
        }
    }

    // =========================================================================
    // PAYMENT REMINDER  (background ScheduledExecutorService)
    // =========================================================================

    /**
     * Starts a daemon thread that polls the system clock every 30 seconds.
     * When the real date/time matches the payer's chosen day and HH:mm,
     * it fires exactly once per calendar day.
     *
     * To convert this to a real notification, replace the body of
     * fireReminder() with: AWT Toolkit.getDefaultToolkit().beep(),
     * JavaMail SMTP, an OS desktop-notification command, etc.
     */
    static void setupReminder(String payerName, double monthlyPayment,
                              int reminderDay, String reminderTime) {
        reminderScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "loan-reminder");
            t.setDaemon(true);
            return t;
        });

        LocalTime targetTime = LocalTime.parse(reminderTime,
                DateTimeFormatter.ofPattern("HH:mm"));

        // Stores the epoch-day of the last firing so we fire at most once/day
        final long[] lastFiredDay = { -1L };

        reminderScheduler.scheduleAtFixedRate(() -> {
            LocalDateTime now       = LocalDateTime.now();
            long          todayDay  = now.toLocalDate().toEpochDay();
            boolean match =
                    now.getDayOfMonth() == reminderDay   &&
                    now.getHour()       == targetTime.getHour()   &&
                    now.getMinute()     == targetTime.getMinute() &&
                    lastFiredDay[0]     != todayDay;

            if (match) {
                lastFiredDay[0] = todayDay;
                fireReminder(payerName, monthlyPayment, now);
            }
        }, 0, 30, TimeUnit.SECONDS);

        System.out.printf("[Reminder set] Day %d of each month at %s.%n",
                reminderDay, reminderTime);
    }

    /**
     * Prints the reminder to stdout and appends a log line to the records file.
     * Replace/augment with your preferred notification mechanism.
     */
    static void fireReminder(String payerName, double monthlyPayment, LocalDateTime when) {
        String ts   = when.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        String line = "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!";
        System.out.println("\n" + line);
        System.out.println("  *** LOAN PAYMENT REMINDER ***");
        System.out.println(line);
        System.out.printf ("  Payer   : %s%n",         payerName);
        System.out.printf ("  Time    : %s%n",         ts);
        System.out.printf ("  Amount  : $%,.2f due today%n", monthlyPayment);
        System.out.println("  Please make your payment to avoid penalties.");
        System.out.println(line + "\n");

        // Log the event back to the records file
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(RECORDS_FILE, true))) {
            bw.write(String.format(
                "  [REMINDER FIRED] %s — $%,.2f — %s%n", payerName, monthlyPayment, ts));
            bw.newLine();
        } catch (IOException ignored) {}
    }

    // =========================================================================
    // CORE CALCULATIONS
    // =========================================================================

    static double calculateMonthlyPayment(double principal, double annualRate, int years) {
        double mr = annualRate / 100.0 / 12.0;
        int    n  = years * 12;
        if (mr == 0) return principal / n;
        return principal * mr * Math.pow(1 + mr, n) / (Math.pow(1 + mr, n) - 1);
    }

    static double calculateTotalPayment(double monthlyPayment, int years) {
        return monthlyPayment * years * 12;
    }

    static double calculateTotalInterest(double totalPayment, double principal) {
        return totalPayment - principal;
    }

    // =========================================================================
    // SUMMARY PRINTERS
    // =========================================================================

    static void printSummary(double principal, double annualRate, int years,
                             double monthlyPayment, double totalPayment, double totalInterest) {
        System.out.println("\n========================================");
        System.out.println("             LOAN SUMMARY               ");
        System.out.println("========================================");
        System.out.printf("  Loan Amount      : $%,.2f%n", principal);
        System.out.printf("  Interest Rate    : %.2f%% per annum%n", annualRate);
        System.out.printf("  Loan Term        : %d years (%d months)%n", years, years * 12);
        System.out.println("----------------------------------------");
        System.out.printf("  Monthly Payment  : $%,.2f%n", monthlyPayment);
        System.out.printf("  Total Payment    : $%,.2f%n", totalPayment);
        System.out.printf("  Total Interest   : $%,.2f%n", totalInterest);
        System.out.printf("  Interest Ratio   : %.1f%%%n", (totalInterest / totalPayment) * 100);
        System.out.println("========================================");
    }

    static void printPayoffSavings(double origTotalInterest, double actualTotalInterest,
                                   int origMonths, int actualMonths) {
        System.out.println("\n========================================");
        System.out.println("          EARLY PAYOFF SAVINGS          ");
        System.out.println("========================================");
        System.out.printf("  Original term    : %d months%n", origMonths);
        System.out.printf("  Paid off at      : month %d%n", actualMonths);
        System.out.printf("  Months saved     : %d%n", origMonths - actualMonths);
        System.out.println("----------------------------------------");
        System.out.printf("  Interest (orig)  : $%,.2f%n", origTotalInterest);
        System.out.printf("  Interest (paid)  : $%,.2f%n", actualTotalInterest);
        System.out.printf("  Interest saved   : $%,.2f%n",
                origTotalInterest - actualTotalInterest);
        System.out.println("========================================");
    }

    // =========================================================================
    // SCHEDULE PRINTERS
    // =========================================================================

    static void printScheduleStandard(double principal, double annualRate,
                                      int years, double monthlyPayment) {
        double mr = annualRate / 100.0 / 12.0;
        int    n  = years * 12;
        double bal = principal;
        String sep = "--------------------------------------------------------------------";
        String hdr = "%-6s | %12s | %12s | %12s | %12s%n";
        String row = "%-6d | %12.2f | %12.2f | %12.2f | %12.2f%n";
        System.out.println("\nAMORTIZATION SCHEDULE (Standard)");
        System.out.println(sep);
        System.out.printf(hdr, "Month", "Opening", "Principal", "Interest", "Closing");
        System.out.println(sep);
        for (int i = 1; i <= n; i++) {
            double open = bal, interest = bal * mr, prin = monthlyPayment - interest;
            if (i == n) { prin = open; bal = 0; } else { bal -= prin; }
            System.out.printf(row, i, open, prin, interest, bal);
        }
        System.out.println(sep);
    }

    static void printScheduleExtraMonthly(double principal, double annualRate,
                                          int years, double monthlyPayment,
                                          double extraMonthly, double origTotalInterest) {
        double mr  = annualRate / 100.0 / 12.0;
        int    n   = years * 12;
        double bal = principal;
        String sep = "------------------------------------------------------------------------";
        String hdr = "%-6s | %12s | %12s | %12s | %10s | %12s%n";
        String row = "%-6d | %12.2f | %12.2f | %12.2f | %10.2f | %12.2f%n";
        System.out.printf("%nAMORTIZATION SCHEDULE  (Extra $%,.2f/month)%n", extraMonthly);
        System.out.println(sep);
        System.out.printf(hdr, "Month", "Opening", "Principal", "Interest", "Extra", "Closing");
        System.out.println(sep);
        double totalIntPaid = 0;
        int    paidOff      = n;
        for (int i = 1; i <= n; i++) {
            double open = bal, interest = bal * mr;
            totalIntPaid += interest;
            double prin = monthlyPayment - interest, extra = extraMonthly;
            if (prin + extra >= bal) { extra = Math.max(0, bal - prin); prin = bal - extra; bal = 0; }
            else                     { bal -= (prin + extra); }
            System.out.printf(row, i, open, prin, interest, extra, bal);
            if (bal <= 0.005) { paidOff = i; break; }
        }
        System.out.println(sep);
        printPayoffSavings(origTotalInterest, totalIntPaid, n, paidOff);
    }

    static void printScheduleLumpSum(double principal, double annualRate,
                                     int years, double monthlyPayment,
                                     double lumpSum, int lumpMonth,
                                     double origTotalInterest) {
        double mr  = annualRate / 100.0 / 12.0;
        int    n   = years * 12;
        double bal = principal;
        String sep = "------------------------------------------------------------------------";
        String hdr = "%-6s | %12s | %12s | %12s | %10s | %12s%n";
        String row = "%-6d | %12.2f | %12.2f | %12.2f | %10s | %12.2f%n";
        System.out.printf("%nAMORTIZATION SCHEDULE  (Lump-sum $%,.2f at month %d)%n",
                lumpSum, lumpMonth);
        System.out.println(sep);
        System.out.printf(hdr, "Month", "Opening", "Principal", "Interest", "Lump-sum", "Closing");
        System.out.println(sep);
        double totalIntPaid = 0;
        int    paidOff      = n;
        for (int i = 1; i <= n; i++) {
            double open = bal, interest = bal * mr;
            totalIntPaid += interest;
            double prin = monthlyPayment - interest, lump = 0;
            if (i == lumpMonth) {
                lump = lumpSum;
                if (prin + lump >= bal) { lump = Math.max(0, bal - prin); prin = bal - lump; bal = 0; }
                else                    { bal -= (prin + lump); }
            } else if (bal <= prin) { prin = bal; bal = 0; }
            else { bal -= prin; }
            String ls = (lump > 0) ? String.format("%,.2f", lump) : "—";
            System.out.printf(row, i, open, prin, interest, ls, bal);
            if (bal <= 0.005) { paidOff = i; break; }
        }
        System.out.println(sep);
        printPayoffSavings(origTotalInterest, totalIntPaid, n, paidOff);
    }
}
