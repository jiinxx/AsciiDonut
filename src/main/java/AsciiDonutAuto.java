import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.atomic.AtomicBoolean;

public class AsciiDonutAuto {

    // Anpassas vid behov: de flesta terminaler har tecken som är ~dubbelt så höga som breda
    private static final double CHAR_ASPECT = 2.0; // hur många "höjder" per "bredd"
    private static final double FILL_RATIO = 0.8; // fyll ~80% av min(cols, rows*aspect)

    public static void main(String[] args) throws Exception {
        // Dölj markör, rensa skärmen och se till att den återställs på exit
        System.out.print("\u001b[?25l\u001b[2J\u001b[H");
        System.out.flush();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                System.out.print("\u001b[?25h\u001b[0m\u001b[2J\u001b[H");
                System.out.flush();
            } catch (Exception ignored) {}
        }));

        // Rotation
        double A = 0.0, B = 0.0;

        // Buffertar (allokeras om när terminalstorlek ändras)
        int width = 0, height = 0;
        double[] zbuf = null;
        char[] out = null;

        // Skala/geo-parametrar som beror på storleken
        double R1 = 1.0, R2 = 2.0, K1 = 1.0, K2 = 5.0;

        // Skuggnivåer
        final char[] shades = ".,-~:;=!*#$@".toCharArray();

        // Enkel “resize”-polling
        long lastSizeCheck = 0;

        // Ctrl-C vakt (valfritt: du kan ta bort detta och låta Ctrl-C bara avbryta JVM)
        AtomicBoolean running = new AtomicBoolean(true);

        while (running.get()) {
            long now = System.currentTimeMillis();
            if (now - lastSizeCheck > 500 || width == 0) {
                int[] size = getTerminalSize();
                if (size[0] != width || size[1] != height) {
                    width = Math.max(40, size[0]);   // rimlig minsta storlek
                    height = Math.max(20, size[1]);

                    zbuf = new double[width * height];
                    out = new char[width * height];

                    // --- Dynamisk skalning ---
                    // "Tillgänglig" storlek i tecken-kvadrat räknat: min(cols, rows*aspect)
                    double span = Math.min(width, height * CHAR_ASPECT) * FILL_RATIO;

                    // Välj torus-radier proportionella mot span
                    // (håll R2 klart större än R1 för tydlig donut)
                    R2 = span / 6.0;     // "stor radie" (centrum→rörtvärsnittet)
                    R1 = span / 16.0;    // "liten radie" (rörtjocklek)

                    // Kameraavstånd: lite större än objektets maxdjup
                    K2 = (R1 + R2) * 2.0;

                    // Projiceringskonstant: baserat på klassisk härledning men skalar efter bredd
                    // Faktor 3/8 ger oftast bra “fOV”; justera gärna för smak
                    K1 = width * K2 * 3.0 / (8.0 * (R1 + R2));
                }
                lastSizeCheck = now;
            }

            // Init-buffert
            for (int i = 0; i < out.length; i++) {
                out[i] = ' ';
                zbuf[i] = 0;
            }

            // Förberäkna trig för rotationerna
            double cosA = Math.cos(A), sinA = Math.sin(A);
            double cosB = Math.cos(B), sinB = Math.sin(B);

            // Vinkelsteg (finare vid stora terminaler)
            double thetaStep = 0.07 * (80.0 / Math.max(60.0, width));
            double phiStep   = 0.02 * (80.0 / Math.max(60.0, width));

            for (double theta = 0; theta < 2 * Math.PI; theta += thetaStep) {
                double cost = Math.cos(theta), sint = Math.sin(theta);

                for (double phi = 0; phi < 2 * Math.PI; phi += phiStep) {
                    double cosp = Math.cos(phi), sinp = Math.sin(phi);

                    // Punkt på torus före rotation
                    double circleX = R2 + R1 * cost;
                    double circleY = R1 * sint;

                    // Roterad punkt + enkel kamera på +Z
                    double x = circleX * (cosB * cosp + sinA * sinB * sinp) - circleY * cosA * sinB;
                    double y = circleX * (sinB * cosp - sinA * cosB * sinp) + circleY * cosA * cosB;
                    double z = K2 + (cosA * circleX * sinp) + (circleY * sinA);

                    double invZ = 1.0 / z;

                    // Projicera till skärmkoordinater
                    int xp = (int) (width  / 2.0 + K1 * invZ * x);
                    int yp = (int) (height / 2.0 - (K1 * invZ * y) / CHAR_ASPECT); // korrigera för cell-höjd

                    // Enkel Lambert-liknande ljusberäkning (approx normal)
                    double nx = cosp * cost * sinB - cosA * cost * sinp - sinA * sint;
                    double ny = -cosp * cost * cosB + cosA * sint;  // lite renare normal
                    double nz = sinB * sinA * cost * sinp + cosA * cosp * cost + cosB * sint;

                    double L = nx + ny + nz; // grov ljusstyrka
                    int shadeIndex = (int) (L * 4 + 8);
                    if (shadeIndex < 0) shadeIndex = 0;
                    if (shadeIndex >= shades.length) shadeIndex = shades.length - 1;

                    if (xp >= 0 && xp < width && yp >= 0 && yp < height) {
                        int idx = xp + yp * width;
                        if (invZ > zbuf[idx]) {
                            zbuf[idx] = invZ;
                            out[idx] = shades[shadeIndex];
                        }
                    }
                }
            }

            // Rita ramen
            StringBuilder sb = new StringBuilder(width * (height + 1));
            sb.append("\u001b[H"); // cursor home
            for (int y = 0; y < height; y++) {
                int off = y * width;
                sb.append(out, off, width).append('\n');
            }
            System.out.print(sb.toString());
            System.out.flush();

            // Rotationstakt
            A += 0.045;
            B += 0.020;

            // ~60 FPS-ish
            try {
                Thread.sleep(16);
            } catch (InterruptedException ie) {
                running.set(false);
            }
        }
    }

    /**
     * Försök läsa terminalstorlek (cols, rows).
     * Prioriterar: tput -> stty -> fallback (80x24).
     */
    private static int[] getTerminalSize() {
        // tput cols / tput lines funkar ofta stabilt på macOS
        Integer cols = tryCommandForInt("sh", "-lc", "tput cols 2>/dev/null");
        Integer rows = tryCommandForInt("sh", "-lc", "tput lines 2>/dev/null");

        if (cols != null && rows != null && cols > 0 && rows > 0) {
            return new int[]{cols, rows};
        }

        // Fallback: stty size
        String[] stty = tryCommandForLine("sh", "-lc", "stty size 2>/dev/null");
        if (stty != null && stty.length == 1) {
            String line = stty[0].trim();
            String[] parts = line.split("\\s+");
            if (parts.length == 2) {
                try {
                    int r = Integer.parseInt(parts[0]);
                    int c = Integer.parseInt(parts[1]);
                    if (c > 0 && r > 0) return new int[]{c, r};
                } catch (NumberFormatException ignored) {}
            }
        }

        // Sista utväg
        return new int[]{80, 24};
    }

    private static Integer tryCommandForInt(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String s = br.readLine();
                if (s != null) {
                    s = s.trim();
                    if (!s.isEmpty()) {
                        return Integer.parseInt(s);
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String[] tryCommandForLine(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = br.readLine();
                if (line != null) return new String[]{line};
            }
        } catch (Exception ignored) {}
        return null;
    }
}

