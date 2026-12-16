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

import io.github.dsheirer.eventbus.MyEventBus;
import io.github.dsheirer.gui.playlist.radioreference.ViewRadioReferenceRequest;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyReference;
import io.github.dsheirer.module.survey.SurveyReference.Comparison;
import io.github.dsheirer.module.survey.SurveyReference.Status;
import io.github.dsheirer.service.radioreference.DistanceFormat;
import io.github.dsheirer.service.radioreference.FrequencyCandidate;
import io.github.dsheirer.service.radioreference.RadioReference;
import io.github.dsheirer.service.radioreference.RadioReferenceFrequencyIndex;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.paint.Color;
import javafx.util.Duration;
import jiconfont.icons.font_awesome.FontAwesome;
import jiconfont.javafx.IconNode;

/**
 * Compares survey entries with the radio reference listings near the user, for the Radio Reference column of the
 * survey table and summary.  The column is blank without a premium account, a user location and a built index.
 */
public class SurveyReferenceSupport
{
    private static final Color MATCH_COLOR = Color.web("#2e9e44");
    private static final Color PARTIAL_COLOR = Color.web("#e0a000");
    private static final Color MISMATCH_COLOR = Color.web("#d03b3b");
    private static final Color LISTED_COLOR = Color.web("#3d85c6");
    private static final Color NOT_LISTED_COLOR = Color.GRAY;

    private final RadioReference mRadioReference;
    private final RadioReferenceFrequencyIndex mIndex;
    private final Runnable mRefresh;
    private final AtomicBoolean mRefreshPending = new AtomicBoolean();
    private final Runnable mIndexListener = this::requestRefresh;
    private final ChangeListener<Boolean> mPremiumListener = (observable, oldValue, newValue) -> requestRefresh();

    /**
     * Constructs an instance
     * @param radioReference service, or null when there's none
     * @param refresh redraws the views when the comparisons can change: called on the JavaFX application thread
     */
    public SurveyReferenceSupport(RadioReference radioReference, Runnable refresh)
    {
        mRadioReference = radioReference;
        mIndex = radioReference != null ? radioReference.getFrequencyIndex() : null;
        mRefresh = refresh;

        if(mIndex != null)
        {
            mIndex.addUpdateListener(mIndexListener);
            mRadioReference.premiumAccountProperty().addListener(mPremiumListener);
            mIndex.start();
        }
    }

    /**
     * Stops listening to the index
     */
    public void dispose()
    {
        if(mIndex != null)
        {
            mIndex.removeUpdateListener(mIndexListener);
            mRadioReference.premiumAccountProperty().removeListener(mPremiumListener);
        }
    }

    /**
     * Redraws once for changes that come together.  Can be called from any thread.
     */
    private void requestRefresh()
    {
        if(mRefreshPending.compareAndSet(false, true))
        {
            Platform.runLater(() -> {
                mRefreshPending.set(false);
                mRefresh.run();
            });
        }
    }

    /**
     * Compares the entry with the listings of its frequency
     * @return comparison, or null when the listings aren't available
     */
    public Comparison compare(SurveyEntry entry)
    {
        if(entry == null || mIndex == null || !mIndex.isAvailable())
        {
            return null;
        }

        return SurveyReference.compare(entry, mIndex.lookup(entry.getFrequency(), SurveyReference.TOLERANCE_HZ),
            mIndex::getSite);
    }

    /**
     * Sort key of an entry: the rank of its comparison, after the ranks when the listings aren't available
     */
    public int getRank(SurveyEntry entry)
    {
        Comparison comparison = compare(entry);
        return comparison != null ? comparison.status().getRank() : Integer.MAX_VALUE;
    }

    /**
     * Text for copying a row
     */
    public String getCopyText(SurveyEntry entry)
    {
        Comparison comparison = compare(entry);
        return comparison != null ? comparison.status().toString() : "";
    }

    /**
     * Full description of the entry's comparison with its listings
     * @return description, or null when the listings aren't available
     */
    public String getDescription(SurveyEntry entry)
    {
        Comparison comparison = compare(entry);
        return comparison != null ? getDescription(comparison, getViewRequest(comparison) != null) : null;
    }

    /**
     * Cell content of an entry: a link that shows the listing in the Radio Reference tab, or a label when there's
     * no listing to show
     * @return node, or null for a blank cell
     */
    public Node createGraphic(SurveyEntry entry)
    {
        Comparison comparison = compare(entry);

        if(comparison == null)
        {
            return null;
        }

        ViewRadioReferenceRequest request = getViewRequest(comparison);
        Tooltip tooltip = tooltip(getDescription(comparison, request != null));
        IconNode icon = icon(comparison.status());

        if(request != null)
        {
            Hyperlink link = new Hyperlink(comparison.status().toString(), icon);
            link.setTooltip(tooltip);
            link.setFocusTraversable(false);
            //Same height as the other cells' text
            link.setPadding(Insets.EMPTY);
            link.setBorder(null);
            link.setOnAction(event -> {
                MyEventBus.getGlobalEventBus().post(request);
                link.setVisited(false);
            });
            return link;
        }

        Label label = new Label(comparison.status().toString(), icon);
        label.setTooltip(tooltip);
        return label;
    }

    /**
     * Cell content of a group of entries: how many of them match their listings
     * @return node, or null for a blank cell
     */
    public Node createGroupGraphic(Collection<SurveyEntry> entries)
    {
        if(entries.isEmpty() || mIndex == null || !mIndex.isAvailable())
        {
            return null;
        }

        Map<Status,Integer> counts = new EnumMap<>(Status.class);

        for(SurveyEntry entry: entries)
        {
            Comparison comparison = compare(entry);

            if(comparison != null)
            {
                counts.merge(comparison.status(), 1, Integer::sum);
            }
        }

        int matches = counts.getOrDefault(Status.MATCH, 0);
        Status summary = matches == entries.size() ? Status.MATCH :
            counts.containsKey(Status.MISMATCH) ? Status.MISMATCH :
            matches > 0 || counts.containsKey(Status.PARTIAL) ? Status.PARTIAL :
            counts.containsKey(Status.LISTED) ? Status.LISTED : Status.NOT_LISTED;
        Label label = new Label(matches + " of " + entries.size() + " match", icon(summary));
        StringBuilder sb = new StringBuilder("Radio Reference comparison of the channels");

        for(Map.Entry<Status,Integer> count: counts.entrySet())
        {
            sb.append("\n").append(count.getKey()).append(": ").append(count.getValue());
        }

        label.setTooltip(tooltip(sb.toString()));
        return label;
    }

    /**
     * Request that shows the compared listing in the Radio Reference tab
     * @return request, or null when the listing isn't known
     */
    private ViewRadioReferenceRequest getViewRequest(Comparison comparison)
    {
        FrequencyCandidate candidate = comparison.candidate();

        if(candidate == null)
        {
            return null;
        }

        if(candidate.isSiteFrequency())
        {
            return ViewRadioReferenceRequest.site(candidate.systemId(), candidate.siteId());
        }

        String sourceKey = mIndex.getSourceKey(candidate);
        return sourceKey != null ? ViewRadioReferenceRequest.frequency(sourceKey, candidate) : null;
    }

    /**
     * Description of the comparison for its tooltip
     */
    static String getDescription(Comparison comparison, boolean viewable)
    {
        FrequencyCandidate candidate = comparison.candidate();

        if(candidate == null)
        {
            return "Radio Reference doesn't list this frequency within " +
                DistanceFormat.format(RadioReferenceFrequencyIndex.RADIUS_KILOMETERS) + " of your location";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Radio Reference: ").append(candidate.title());

        if(candidate.alphaTag() != null && !candidate.alphaTag().equals(candidate.title()))
        {
            sb.append(" (").append(candidate.alphaTag()).append(")");
        }

        sb.append("\n").append(candidate.mode() != null ? candidate.mode() : "Unknown mode");

        if(candidate.use() != null)
        {
            sb.append(" · ").append(candidate.use());
        }

        if(candidate.tone() != null)
        {
            sb.append(" · ").append(candidate.tone());
        }

        if(candidate.source() != null)
        {
            sb.append("\n").append(candidate.source());
        }

        if(!Double.isNaN(comparison.distanceKilometers()))
        {
            sb.append("\n").append(DistanceFormat.format(comparison.distanceKilometers())).append(" away");
        }

        if(comparison.status() == Status.LISTED)
        {
            sb.append("\n\nThe survey didn't identify this signal");
        }

        if(!comparison.agreements().isEmpty())
        {
            sb.append("\n\nAgrees:");

            for(String agreement: comparison.agreements())
            {
                sb.append("\n  ").append(agreement);
            }
        }

        if(!comparison.differences().isEmpty())
        {
            sb.append("\n\nDiffers:");

            for(String difference: comparison.differences())
            {
                sb.append("\n  ").append(difference);
            }
        }

        if(viewable)
        {
            sb.append("\n\nClick to view it in the Radio Reference tab");
        }

        return sb.toString();
    }

    private static Tooltip tooltip(String text)
    {
        Tooltip tooltip = new Tooltip(text);
        tooltip.setShowDuration(Duration.seconds(30));
        return tooltip;
    }

    /**
     * Icon of a comparison status
     */
    static IconNode icon(Status status)
    {
        IconNode icon = switch(status)
        {
            case LISTED -> new IconNode(FontAwesome.INFO_CIRCLE);
            case MATCH -> new IconNode(FontAwesome.CHECK_CIRCLE);
            case MISMATCH -> new IconNode(FontAwesome.TIMES_CIRCLE);
            case NOT_LISTED -> new IconNode(FontAwesome.MINUS_CIRCLE);
            case PARTIAL -> new IconNode(FontAwesome.EXCLAMATION_CIRCLE);
        };

        icon.setIconSize(14);
        icon.setFill(switch(status)
        {
            case LISTED -> LISTED_COLOR;
            case MATCH -> MATCH_COLOR;
            case MISMATCH -> MISMATCH_COLOR;
            case NOT_LISTED -> NOT_LISTED_COLOR;
            case PARTIAL -> PARTIAL_COLOR;
        });
        return icon;
    }
}
