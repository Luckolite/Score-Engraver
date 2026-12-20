package org.scoreengraver;

import java.util.Map;
import static org.scoreengraver.StringTechnique.Sign;

/** Standalone playing signs shared by articulation, symbol and inline text imports.
 * Omits combining strokes and stem components that need a note-specific anchor. */
final class ExtendedTechniques {
    private ExtendedTechniques() {}

    static void register(Map<String, Sign> signs) {
        signs.put("windFlatEmbouchure", new Sign(0xe5fb, 1.49, 1.58));
        signs.put("windSharpEmbouchure", new Sign(0xe5fc, 1.49, 1.58));
        signs.put("windRelaxedEmbouchure", new Sign(0xe5fd, 1.89, 1.9));
        signs.put("windLessRelaxedEmbouchure", new Sign(0xe5fe, 1.89, 1.9));
        signs.put("windTightEmbouchure", new Sign(0xe5ff, 1.75, 1.75));
        signs.put("windLessTightEmbouchure", new Sign(0xe600, 1.89, 1.9));
        signs.put("windVeryTightEmbouchure", new Sign(0xe601, 0, 1.89, 1.89, .01));
        signs.put("windWeakAirPressure", new Sign(0xe602, 2.35, 1.34));
        signs.put("windStrongAirPressure", new Sign(0xe603, 2.22, 1.2));
        signs.put("windReedPositionNormal", new Sign(0xe604, .8, 1.69));
        signs.put("windReedPositionOut", new Sign(0xe605, .8, 1.69));
        signs.put("windReedPositionIn", new Sign(0xe606, .8, 1.69));
        signs.put("windMouthpiecePop", new Sign(0xe60a, 1.55, 2.32));
        signs.put("windRimOnly", new Sign(0xe60b, 1.22, 1.22));

        signs.put("pluckedPlectrum", new Sign(0xe63a, 1.77, 2));

        signs.put("vocalMouthClosed", new Sign(0xe640, 1.5, .41));
        signs.put("vocalMouthSlightlyOpen", new Sign(0xe641, 1.5, .73));
        signs.put("vocalMouthOpen", new Sign(0xe642, 1.5, .93));
        signs.put("vocalMouthWideOpen", new Sign(0xe643, 1.5, 1.33));
        signs.put("vocalMouthPursed", new Sign(0xe644, 1, .93));
        signs.put("vocalsSussurando", new Sign(0xe646, -.52, 1.04, 1.59, 0));
        signs.put("vocalNasalVoice", new Sign(0xe647, 1.38, 2));
        signs.put("vocalTongueClickStockhausen", new Sign(0xe648, 2.72, 2));
        signs.put("vocalFingerClickStockhausen", new Sign(0xe649, 2.68, 2));
        signs.put("vocalTongueFingerClickStockhausen", new Sign(0xe64a, 2.67, 2));

        signs.put("keyboardLeftPedalPictogram", new Sign(0xe65e, -.07, 1.84, 2.07, .09));
        signs.put("keyboardMiddlePedalPictogram", new Sign(0xe65f, -.07, 1.84, 2.07, .09));
        signs.put("keyboardRightPedalPictogram", new Sign(0xe660, -.07, 1.84, 2.07, .09));
        signs.put("keyboardPluckInside", new Sign(0xe667, 0, 1.98, 1.98, 1.14));
        signs.put("keyboardBebung2DotsAbove", new Sign(0xe668, -.01, 1.79, .96, 0));
        signs.put("keyboardBebung2DotsBelow", new Sign(0xe669, -.01, 1.79, .96, 0));
        signs.put("keyboardBebung3DotsAbove", new Sign(0xe66a, -.01, 2.31, .96, 0));
        signs.put("keyboardBebung3DotsBelow", new Sign(0xe66b, -.01, 2.31, .96, 0));
        signs.put("keyboardBebung4DotsAbove", new Sign(0xe66c, 2.85, .96));
        signs.put("keyboardBebung4DotsBelow", new Sign(0xe66d, 2.85, .96));
        signs.put("keyboardPlayWithRH", new Sign(0xe66e, 1.57, 4.07));
        signs.put("keyboardPlayWithRHEnd", new Sign(0xe66f, 1.57, 4.07));
        signs.put("keyboardPlayWithLH", new Sign(0xe670, 1.57, 4.07));
        signs.put("keyboardPlayWithLHEnd", new Sign(0xe671, 1.57, 4.07));

        signs.put("harpSalzedoSlideWithSuppleness", new Sign(0xe684, -.01, 2.3, 3.13, 0));
        signs.put("harpSalzedoOboicFlux", new Sign(0xe685, -.08, 5.69, 1, 0));
        signs.put("harpSalzedoThunderEffect", new Sign(0xe686, 0, 3.2, 3.14, .01));
        signs.put("harpSalzedoWhistlingSounds", new Sign(0xe687, 0, 2.14, 3.13, .01));
        signs.put("harpSalzedoMetallicSounds", new Sign(0xe688, 0, 1.65, 2.07, .38));
        signs.put("harpSalzedoTamTamSounds", new Sign(0xe689, 2.26, 2.26));
        signs.put("harpSalzedoPlayUpperEnd", new Sign(0xe68a, -.06, 3.57, 2.14, 0));
        signs.put("harpSalzedoTimpanicSounds", new Sign(0xe68b, 2.26, 2.26));
        signs.put("harpSalzedoMuffleTotally", new Sign(0xe68c, 2.13, 2.13));
        signs.put("harpSalzedoFluidicSoundsLeft", new Sign(0xe68d, .9, .99));
        signs.put("harpSalzedoFluidicSoundsRight", new Sign(0xe68e, -.01, 1.4, 1, 0));
        signs.put("harpMetalRod", new Sign(0xe68f, 2.81, 2.27));
        signs.put("harpTuningKey", new Sign(0xe690, 3.01, 2.99));
        signs.put("harpTuningKeyGlissando", new Sign(0xe693, 3.28, 4.01));
        signs.put("harpSalzedoAeolianAscending", new Sign(0xe695, 1.93, 4.95));
        signs.put("harpSalzedoAeolianDescending", new Sign(0xe696, 0, 1.93, 3.66, 1.29));
        signs.put("harpSalzedoDampLowStrings", new Sign(0xe697, -.25, 1.63, 2.82, .25));
        signs.put("harpSalzedoDampBothHands", new Sign(0xe698, -.25, 3.04, 1.38, .25));
        signs.put("harpSalzedoDampBelow", new Sign(0xe699, -.25, 1.63, 1.38, 1.03));
        signs.put("harpSalzedoDampAbove", new Sign(0xe69a, -.25, 1.63, 2.16, .25));
        signs.put("harpSalzedoMetallicSoundsOneString", new Sign(0xe69b, 0, 1.65, 2.08, .39));
        signs.put("harpSalzedoIsolatedSounds", new Sign(0xe69c, 2.15, 2.15));
        signs.put("harpSalzedoSnareDrum", new Sign(0xe69d, 2, 2));

        signs.put("pictXylTenor", new Sign(0xe6a2, 4.79, 3.12));
        signs.put("pictXylBass", new Sign(0xe6a3, 4.79, 3.12));
        signs.put("pictXylTrough", new Sign(0xe6a4, 4.79, 3.12));
        signs.put("pictXylTenorTrough", new Sign(0xe6a5, 4.79, 3.12));
        signs.put("pictVibMotorOff", new Sign(0xe6a8, 4.79, 3.12));
        signs.put("pictGlspSmithBrindle", new Sign(0xe6aa, 5.01, 2.24));
        signs.put("pictXylSmithBrindle", new Sign(0xe6ab, 5.87, 2.24));
        signs.put("pictMarSmithBrindle", new Sign(0xe6ac, 6.29, 2.24));
        signs.put("pictVibSmithBrindle", new Sign(0xe6ad, 5.87, 2.24));
        signs.put("pictBambooChimes", new Sign(0xe6c3, 4.08, 3.5));
        signs.put("pictShellChimes", new Sign(0xe6c4, 4.08, 3.5));
        signs.put("pictGlassTubeChimes", new Sign(0xe6c5, 4.08, 3.47));
        signs.put("pictGlassPlateChimes", new Sign(0xe6c6, 4.08, 3.46));
        signs.put("pictMetalTubeChimes", new Sign(0xe6c7, 4.08, 3.45));
        signs.put("pictMetalPlateChimes", new Sign(0xe6c8, 4.08, 3.45));
        signs.put("pictBeaterSoftXylophone", new Sign(0xe7db, 2.18, 2.65));
        signs.put("pictBeaterMalletDown", new Sign(0xe7ec, 1.62, 2.98));
        signs.put("pictStickShot", new Sign(0xe7f0, 1.8, 1.8));
        signs.put("pictScrapeCenterToEdge", new Sign(0xe7f1, 3.13, 3.13));
        signs.put("pictScrapeEdgeToCenter", new Sign(0xe7f2, 3.13, 3.13));
        signs.put("pictScrapeAroundRim", new Sign(0xe7f3, 3.14, 3.13));
        signs.put("pictOpenRimShot", new Sign(0xe7f5, 0, 1.15, 1.14, .01));
        signs.put("pictHalfOpen1", new Sign(0xe7f6, 1.15, 1.15));
        signs.put("pictHalfOpen2", new Sign(0xe7f7, 0, 1.15, 1.38, .25));
        signs.put("pictOpen", new Sign(0xe7f8, 1.15, 1.15));
        signs.put("pictDamp1", new Sign(0xe7f9, -.25, 1.63, 1.38, .25));
        signs.put("pictDamp2", new Sign(0xe7fa, 0, 2.83, 3.16, .01));
        signs.put("pictDamp3", new Sign(0xe7fb, 0, 2.83, 3.16, .01));
        signs.put("pictDamp4", new Sign(0xe7fc, 0, 2.83, 3.16, .01));
        signs.put("pictCenter2", new Sign(0xe7ff, 2.14, 2.14));
        signs.put("pictCenter3", new Sign(0xe800, 2.14, 2.14));
        signs.put("pictRim1", new Sign(0xe801, 2.51, 2.14));
        signs.put("pictRim2", new Sign(0xe802, 2.14, 2.14));
        signs.put("pictRim3", new Sign(0xe803, 2.14, 2.14));
        signs.put("pictNormalPosition", new Sign(0xe804, 2.14, 2.14));
        signs.put("pictChokeCymbal", new Sign(0xe805, .61, 1.01));
        signs.put("pictRightHandSquare", new Sign(0xe806, 1.13, 1.13));
        signs.put("pictLeftHandCircle", new Sign(0xe807, .5, .75));
        signs.put("pictScrapeAroundRimClockwise", new Sign(0xe80e, 3.14, 3.13));

        signs.put("guitarVibratoBarScoop", new Sign(0xe830, 2.02, 2.11));
        signs.put("guitarVibratoBarDip", new Sign(0xe831, 2.13, 2.1));
        signs.put("guitarShake", new Sign(0xe832, -.01, 4.59, 1.43, 0));
        signs.put("guitarOpenPedal", new Sign(0xe83d, 1.15, 1.15));
        signs.put("guitarHalfOpenPedal", new Sign(0xe83e, 1.15, 1.15));
        signs.put("guitarClosePedal", new Sign(0xe83f, 0, 1.15, 1.14, .01));
        signs.put("guitarFadeIn", new Sign(0xe843, 1.45, 1.46));
        signs.put("guitarFadeOut", new Sign(0xe844, 1.45, 1.46));
        signs.put("guitarVolumeSwell", new Sign(0xe845, 2.9, 1.46));
        signs.put("guitarStrumUp", new Sign(0xe846, .92, 2.11));
        signs.put("guitarStrumDown", new Sign(0xe847, .92, 2.11));
        signs.put("guitarBarreFull", new Sign(0xe848, 0, 1.58, 1.91, .06));
        signs.put("guitarBarreHalf", new Sign(0xe849, 0, 3.34, 1.9, .06));

        signs.put("accdnPush", new Sign(0xe8cb, .92, 2.3));
        signs.put("accdnPull", new Sign(0xe8cc, .92, 2.3));
        signs.put("accdnRicochet2", new Sign(0xe8cd, 1.56, 2.94));
        signs.put("accdnRicochet3", new Sign(0xe8ce, 1.84, 2.94));
        signs.put("accdnRicochet4", new Sign(0xe8cf, 2.52, 2.94));
        signs.put("accdnRicochet5", new Sign(0xe8d0, 3.08, 2.94));
        signs.put("accdnRicochet6", new Sign(0xe8d1, 3.76, 2.94));

        signs.put("stringsDownBowTowardsBody", new Sign(0xee80, 1.25, 1.28));
        signs.put("stringsUpBowTowardsBody", new Sign(0xee81, 1, 2));
        signs.put("stringsDownBowAwayFromBody", new Sign(0xee82, 1.25, 1.28));
        signs.put("stringsUpBowAwayFromBody", new Sign(0xee83, 1.2, 2.32));
        signs.put("stringsDownBowBeyondBridge", new Sign(0xee84, 1.25, 1.28));
        signs.put("stringsUpBowBeyondBridge", new Sign(0xee85, 1, 2.35));
        signs.put("stringsScrapeParallelInward", new Sign(0xee86, 1.89, .64));
        signs.put("stringsScrapeParallelOutward", new Sign(0xee87, 1.89, .64));
        signs.put("stringsScrapeCircularClockwise", new Sign(0xee88, -.01, 1.29, 1.82, 0));
        signs.put("stringsScrapeCircularCounterclockwise", new Sign(0xee89, 1.29, 1.82));
        signs.put("stringsTripleChopInward", new Sign(0xee8a, 1.89, 2.52));
        signs.put("stringsTripleChopOutward", new Sign(0xee8b, 1.89, 2.52));
    }
}
