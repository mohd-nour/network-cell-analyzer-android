package com.example.netcellanalyzer;

/**
 * Works out band and frequency from the channel number a tower broadcasts. The numbering is the
 * same in every country: 3GPP TS 36.101 (4G), 38.104 (5G), 25.101 (3G) and 45.005 (2G).
 */
public final class Bands {
    private Bands() {}

    // band, lowest downlink frequency in tenths of MHz, first and last downlink channel
    private static final int[][] LTE = {
            {1, 21100, 0, 599}, {2, 19300, 600, 1199}, {3, 18050, 1200, 1949},
            {4, 21100, 1950, 2399}, {5, 8690, 2400, 2649}, {6, 8750, 2650, 2749},
            {7, 26200, 2750, 3449}, {8, 9250, 3450, 3799}, {9, 18449, 3800, 4149},
            {10, 21100, 4150, 4749}, {11, 14759, 4750, 4949}, {12, 7290, 5010, 5179},
            {13, 7460, 5180, 5279}, {14, 7580, 5280, 5379}, {17, 7340, 5730, 5849},
            {18, 8600, 5850, 5999}, {19, 8750, 6000, 6149}, {20, 7910, 6150, 6449},
            {21, 14959, 6450, 6599}, {22, 35100, 6600, 7399}, {23, 21800, 7500, 7699},
            {24, 15250, 7700, 8039}, {25, 19300, 8040, 8689}, {26, 8590, 8690, 9039},
            {27, 8520, 9040, 9209}, {28, 7580, 9210, 9659}, {29, 7170, 9660, 9769},
            {30, 23500, 9770, 9869}, {31, 4625, 9870, 9919}, {32, 14520, 9920, 10359},
            {33, 19000, 36000, 36199}, {34, 20100, 36200, 36349}, {35, 18500, 36350, 36949},
            {36, 19300, 36950, 37549}, {37, 19100, 37550, 37749}, {38, 25700, 37750, 38249},
            {39, 18800, 38250, 38649}, {40, 23000, 38650, 39649}, {41, 24960, 39650, 41589},
            {42, 34000, 41590, 43589}, {43, 36000, 43590, 45589}, {44, 7030, 45590, 46589},
            {45, 14470, 46590, 46789}, {46, 51500, 46790, 54539}, {47, 58550, 54540, 55239},
            {48, 35500, 55240, 56739}, {49, 35500, 56740, 58239}, {50, 14320, 58240, 59089},
            {51, 14270, 59090, 59139}, {52, 33000, 59140, 60139}, {53, 24835, 60140, 60254},
            {65, 21100, 65536, 66435}, {66, 21100, 66436, 67335}, {67, 7380, 67336, 67535},
            {68, 7530, 67536, 67835}, {69, 25700, 67836, 68335}, {70, 19950, 68336, 68585},
            {71, 6170, 68586, 68935}, {72, 4610, 68936, 68985}, {73, 4600, 68986, 69035},
            {74, 14750, 69036, 69465}, {75, 14320, 69466, 70315}, {76, 14270, 70316, 70365},
            {85, 7280, 70366, 70545}, {87, 4200, 70546, 70595}, {88, 4220, 70596, 70645}};
    // band, frequency offset in MHz, first and last downlink channel
    private static final int[][] WCDMA = {
            {19, 735, 712, 763}, {3, 1575, 1162, 1513}, {4, 1805, 1537, 1738},
            {8, 340, 2937, 3088}, {5, 0, 4357, 4458}, {9, 0, 9237, 9387}, {2, 0, 9662, 9938},
            {1, 0, 10562, 10838}};

    public static Integer fromEarfcn(int channel) {
        int[] row = find(LTE, channel);
        return row == null ? null : (Integer) row[0];
    }

    public static Float lteMegahertz(int channel) {
        int[] row = find(LTE, channel);
        return row == null ? null : (Float) ((row[1] + channel - row[2]) / 10f);
    }

    public static Integer fromUarfcn(int channel) {
        int[] row = find(WCDMA, channel);
        return row == null ? null : (Integer) row[0];
    }

    public static Float wcdmaMegahertz(int channel) {
        int[] row = find(WCDMA, channel);
        return row == null ? null : (Float) (row[1] + channel / 5f);
    }

    /** 5G channels need no table: one global formula covers them all. No band is below 410 MHz. */
    public static Float nrMegahertz(int channel) {
        if (channel < 82000 || channel > 3279165) return null;
        if (channel < 600000) return channel * 0.005f;
        if (channel < 2016667) return 3000 + (channel - 600000) * 0.015f;
        return 24250.08f + (channel - 2016667) * 0.06f;
    }

    /**
     * GSM bands named by their 4G equivalents: 900 is 8, 1800 is 3, 850 is 5, 1900 is 2. Channels
     * 512 to 810 exist in both 1800 and 1900, so the country code decides. Codes starting with 3
     * are North America (1900). Codes starting with 7 are South and Central America, where both
     * are used, so the band stays unknown.
     */
    public static Integer fromArfcn(int channel, String countryCode) {
        if ((channel >= 0 && channel <= 124) || (channel >= 975 && channel <= 1023)) return 8;
        if (channel >= 128 && channel <= 251) return 5;
        if (channel > 810 && channel <= 885) return 3;
        if (channel < 512 || channel > 810 || countryCode == null) return null;
        if (countryCode.startsWith("3")) return 2;
        return countryCode.startsWith("7") ? null : (Integer) 3;
    }

    public static Float gsmMegahertz(int channel, String countryCode) {
        Integer band = fromArfcn(channel, countryCode);
        if (band == null) return null;
        switch (band) {
            case 8: return 935 + (channel > 124 ? channel - 1024 : channel) / 5f;
            case 5: return 869.2f + (channel - 128) / 5f;
            case 3: return 1805.2f + (channel - 512) / 5f;
            default: return 1930.2f + (channel - 512) / 5f;
        }
    }

    private static int[] find(int[][] table, int channel) {
        for (int[] row : table) if (channel >= row[2] && channel <= row[3]) return row;
        return null;
    }
}
