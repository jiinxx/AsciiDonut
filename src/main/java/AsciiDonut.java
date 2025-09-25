public class AsciiDonut {
    public static void main(String[] args) throws Exception {
        final double CHAR_ASPECT = 2.0;
        final int width = 160;
        final int height = 64;

        final double R1 = 1.0;      // liten radie (rör)
        final double R2 = 2.0;      // stor radie (avstånd från centrum)
        final double K2 = 6.0;      // avstånd från kamera
        //final double K1 = width * K2 * 3.0 / (8.0 * (R1 + R2)); // proj konstant
        final double K1 = 100.0;

        // Ljus / skuggning (mörkast -> ljusast)
        final char[] shades = ".,-~:;=!*#$@".toCharArray();

        double A = 0.0; // rotation runt x
        double B = 0.0; // rotation runt z

        // Rensa skärmen en gång
        System.out.print("\u001b[2J");
        System.out.flush();

        while (true) {
            // Djup- och teckenbuffert
            double[] zbuf = new double[width * height];
            char[] out = new char[width * height];
            for (int i = 0; i < out.length; i++) {
                out[i] = ' ';
                zbuf[i] = 0;
            }

            // Förberäkna sinus/cos för A och B
            double cosA = Math.cos(A), sinA = Math.sin(A);
            double cosB = Math.cos(B), sinB = Math.sin(B);

            // Gå runt “röret” (theta) och runt “cirkeln” (phi)
            for (double theta = 0; theta < 2 * Math.PI; theta += 0.07) {
                double cost = Math.cos(theta), sint = Math.sin(theta);

                for (double phi = 0; phi < 2 * Math.PI; phi += 0.02) {
                    double cosp = Math.cos(phi), sinp = Math.sin(phi);

                    // 3D-punkt på torus före rotation
                    double circleX = R2 + R1 * cost;
                    double circleY = R1 * sint;

                    // Rotera runt X (A) och Z (B), samt perspektivprojektion
                    double x = circleX * (cosB * cosp + sinA * sinB * sinp) - circleY * cosA * sinB;
                    double y = circleX * (sinB * cosp - sinA * cosB * sinp) + circleY * cosA * cosB;
                    double z = K2 + cosA * circleX * sinp + circleY * sinA;
                    double invZ = 1.0 / z;

                    int xp = (int) (width  / 2 + K1 * invZ * x);
                    int yp = (int) (height / 2 - K1 * invZ * y / CHAR_ASPECT); // minus för att vända Y uppåt

                    // En approx på yt-normalens ljus (Lambert) mot en ljuskälla
                    double lx = cosp * cost * sinB - cosA * cost * sinp - sinA * sint;
                    double ly = -cosp * cost * cosB - cosA * cost * sinp * 0 + sinA * sint * 0; // förenklad
                    double lz = sinB * sinA * cost * sinp + cosA * cosp * cost + cosB * sint;

                    // “Normaliserat” ljusvärde -> index i shades
                    double L = lx + ly + lz;          // ungefärlig ljusstyrka
                    int shadeIndex = (int) (L * 4 + 8); // skala/offset till 0..11
                    if (shadeIndex < 0) shadeIndex = 0;
                    if (shadeIndex >= shades.length) shadeIndex = shades.length - 1;

                    // Sätt pixel om inom ruta och närmare (z-buffer)
                    if (xp >= 0 && xp < width && yp >= 0 && yp < height) {
                        int idx = xp + yp * width;
                        if (invZ > zbuf[idx]) {
                            zbuf[idx] = invZ;
                            out[idx] = shades[shadeIndex];
                        }
                    }
                }
            }

            // Flytta kursorn till övre vänstra hörnet och skriv ramen
            StringBuilder sb = new StringBuilder(width * (height + 1));
            sb.append("\u001b[H"); // cursor home
            for (int y = 0; y < height; y++) {
                int off = y * width;
                sb.append(out, off, width).append('\n');
            }
            System.out.print(sb.toString());
            System.out.flush();

            // uppdatera rotation
            A += 0.04;
            B += 0.02;

            // ~60 FPS-ish
            Thread.sleep(16);
        }
    }
}

