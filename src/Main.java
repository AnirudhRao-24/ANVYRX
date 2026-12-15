public class Main {
    public static void main(String[] args) throws Exception {
        for (String arg : args) {
            int eq = arg.indexOf('=');
            if (eq > 0) {
                try {
                    Search.setTuneParam(arg.substring(0, eq).trim().toLowerCase(), Integer.parseInt(arg.substring(eq + 1).trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        new Uci().loop();
    }
}
