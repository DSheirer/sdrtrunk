/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.gui.survey;

import io.github.dsheirer.module.survey.SurveyConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Survey frequency range text tests
 */
public class SurveyViewTest
{
    @Test
    void parsesAndFormatsRanges()
    {
        List<SurveyConfiguration.FrequencyRange> ranges = SurveyView.parseRanges(" 851-869 ; 450.5 - 451.0125,");
        assertEquals(List.of(new SurveyConfiguration.FrequencyRange(851_000_000, 869_000_000),
            new SurveyConfiguration.FrequencyRange(450_500_000, 451_012_500)), ranges);
        assertEquals("851-869, 450.5-451.0125", SurveyView.formatRanges(ranges));
        assertEquals(List.of(), SurveyView.parseRanges("  "));
    }

    @Test
    void rejectsInvalidRanges()
    {
        assertThrows(IllegalArgumentException.class, () -> SurveyView.parseRanges("851"));
        assertThrows(IllegalArgumentException.class, () -> SurveyView.parseRanges("869-851"));
        assertThrows(IllegalArgumentException.class, () -> SurveyView.parseRanges("abc-def"));
    }

    @Test
    void formatsTheTimeLeftOfATimedSurvey()
    {
        assertEquals("1:00:00", SurveyView.formatTimeLeft(3_600_000));
        assertEquals("59:59", SurveyView.formatTimeLeft(3_599_000));
        //Part of a second left counts as a second, so it reaches 0:00 when the survey ends
        assertEquals("0:01", SurveyView.formatTimeLeft(1));
        assertEquals("0:00", SurveyView.formatTimeLeft(0));
        assertEquals("0:00", SurveyView.formatTimeLeft(-5000));
        assertEquals("2:05:09", SurveyView.formatTimeLeft((2 * 3600 + 5 * 60 + 9) * 1000L));
    }
}
