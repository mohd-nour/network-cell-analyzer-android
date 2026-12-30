package com.example.netcellanalyzer;

/** Works out the frequency band from the channel number the tower broadcasts. */
public final class Bands {
    private Bands() {}

    // band, first and last downlink channel
    private static final int[][] LTE = {
            {1, 0, 599}, {2, 600, 1199}, {3, 1200, 1949}, {4, 1950, 2399}, {5, 2400, 2649},
            {7, 2750, 3449}, {8, 3450, 3799}, {12, 5010, 5179}, {13, 5180, 5279},
            {17, 5730, 5849}, {20, 6150, 6449}, {25, 8040, 8689}, {26, 8690, 9039},
            {28, 9210, 9659}, {38, 37750, 38249}, {39, 38250, 38649}, {40, 38650, 39649},
            {41, 39650, 41589}, {42, 41590, 43589}, {43, 43590, 45589}, {66, 66436, 67335},
            {71, 68586, 68935}};
    private static final int[][] WCDMA = {
            {4, 1537, 1738}, {8, 2937, 3088}, {5, 4357, 4458}, {2, 9662, 9938}, {1, 10562, 10838}};
    // band, approximate MHz
    private static final int[][] MHZ = {
            {1, 2100}, {2, 1900}, {3, 1800}, {4, 1700}, {5, 850}, {7, 2600}, {8, 900}, {12, 700},
            {13, 700}, {17, 700}, {20, 800}, {25, 1900}, {26, 850}, {28, 700}, {38, 2600},
            {39, 1900}, {40, 2300}, {41, 2500}, {42, 3500}, {43, 3700}, {66, 1700}, {71, 600},
            {77, 3700}, {78, 3500}, {79, 4700}, {257, 28000}, {258, 26000}, {260, 39000},
            {261, 28000}};

    public static Integer fromEarfcn(int earfcn) {
        return find(LTE, earfcn);
    }

    public static Integer fromUarfcn(int uarfcn) {
        return find(WCDMA, uarfcn);
    }

    /** GSM 900 shares its frequencies with band 8, and GSM 1800 with band 3. */
    public static Integer fromArfcn(int arfcn) {
        if ((arfcn >= 0 && arfcn <= 124) || (arfcn >= 975 && arfcn <= 1023)) return 8;
        if (arfcn >= 512 && arfcn <= 885) return 3;
        return null;
    }

    public static Integer megahertz(int band) {
        for (int[] row : MHZ) if (row[0] == band) return row[1];
        return null;
    }

    private static Integer find(int[][] table, int channel) {
        for (int[] row : table) if (channel >= row[1] && channel <= row[2]) return row[0];
        return null;
    }
}
