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

import io.github.dsheirer.module.analyze.OpcodeCount;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyEvidence;
import io.github.dsheirer.module.survey.SurveyRecording;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Panel beside the survey table or summary, its width set by the user with a split pane divider, that shows
 * everything known about the selected signal: its measurements, identification details, signaling, heuristics,
 * radio reference comparison and recordings.
 */
public class SurveyDetailsPanel extends VBox
{
    private static final double PANEL_WIDTH = 340;
    private static final double MIN_WIDTH = 220;
    private static final double NAME_WIDTH = 105;
    /**
     * Property of a grid that is a table: the copied text separates its cells with tabs
     */
    private static final String TABLE = "survey.details.table";
    private final SurveyReferenceSupport mReference;
    private final VBox mContent = new VBox(10);
    private final Label mTitle = new Label();
    private final Label mSubtitle = new Label();
    private final Button mCopyButton = new Button("Copy");
    private final Button mReevaluateButton = new Button("Re-evaluate");
    private final Tooltip mReevaluateTooltip = new Tooltip();
    private final String mPrompt;
    private SurveyEntry mEntry;
    private SurveyView.SignalReevaluator mReevaluator;

    /**
     * Constructs an instance
     * @param reference for comparing the signal with its radio reference listings
     * @param prompt shown when no signal is selected
     */
    public SurveyDetailsPanel(SurveyReferenceSupport reference, String prompt)
    {
        mReference = reference;
        mPrompt = prompt;
        //The split pane divider sets the width, from the minimum up
        setMinWidth(MIN_WIDTH);
        setPrefWidth(PANEL_WIDTH);
        setSpacing(6);
        getStyleClass().add("survey-details");

        mTitle.setStyle("-fx-font-size: 1.25em; -fx-font-weight: bold;");
        mSubtitle.setWrapText(true);
        mCopyButton.setTooltip(new Tooltip("Copies everything shown in the details"));
        mCopyButton.setOnAction(event -> {
            if(mEntry != null)
            {
                ClipboardContent content = new ClipboardContent();
                content.putString(getCopyText());
                Clipboard.getSystemClipboard().setContent(content);
            }
        });
        mReevaluateButton.setTooltip(mReevaluateTooltip);
        mReevaluateButton.setOnAction(event -> {
            if(mEntry != null && mReevaluator != null)
            {
                mReevaluator.reevaluate(mEntry);
            }
        });
        mReevaluateButton.setVisible(false);
        mReevaluateButton.setManaged(false);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        VBox titles = new VBox(2, mTitle, mSubtitle);
        titles.setMinWidth(0);
        HBox.setHgrow(titles, Priority.SOMETIMES);
        HBox buttons = new HBox(4, mReevaluateButton, mCopyButton);
        buttons.setMinWidth(Region.USE_PREF_SIZE);
        HBox header = new HBox(6, titles, spacer, buttons);
        header.setPadding(new Insets(6, 6, 0, 6));

        mContent.setPadding(new Insets(0, 8, 8, 6));
        mContent.setFillWidth(true);
        ScrollPane scrollPane = new ScrollPane(mContent);
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 0;");
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        getChildren().addAll(header, scrollPane);
        show(null);
    }

    /**
     * Sets the re-evaluator of the Re-evaluate button.  JavaFX thread.
     * @param reevaluator, or null to hide the button
     */
    public void setReevaluator(SurveyView.SignalReevaluator reevaluator)
    {
        mReevaluator = reevaluator;
        mReevaluateButton.setVisible(reevaluator != null);
        mReevaluateButton.setManaged(reevaluator != null);
        refreshActions();
    }

    /**
     * Updates the Re-evaluate button for the signal shown and whether it can be re-evaluated now.  The button stays
     * enabled when it can't, and says why when clicked: a disabled button shows no tooltip.  JavaFX thread.
     */
    public void refreshActions()
    {
        boolean reevaluating = mReevaluator != null && mEntry != null && mReevaluator.isReevaluating(mEntry);
        String reason = mReevaluator != null && mEntry != null ? mReevaluator.getUnavailableReason(mEntry) : null;
        mReevaluateButton.setText(reevaluating ? "Re-evaluating\u2026" : "Re-evaluate");
        mReevaluateButton.setDisable(mEntry == null || reevaluating);
        mReevaluateTooltip.setText(reason != null ? reason : "Extracts this signal's channel from the recording " +
            "playing in the survey spectral display and analyzes it again, replacing its identification");
    }

    /**
     * Id of the signal shown, or -1 when none is shown
     */
    public int getEntryId()
    {
        return mEntry != null ? mEntry.getId() : -1;
    }

    /**
     * Shows the signal, or a prompt to select one.  JavaFX thread.
     * @param entry to show, or null
     */
    public void show(SurveyEntry entry)
    {
        mEntry = entry;
        mContent.getChildren().clear();
        mCopyButton.setDisable(entry == null);
        refreshActions();

        if(entry == null)
        {
            mTitle.setText("Signal Details");
            mSubtitle.setText(mPrompt);
            return;
        }

        mTitle.setText(SurveyView.MHZ.format(entry.getFrequency() / 1E6) + " MHz");
        mSubtitle.setText(entry.getProtocol() != null && !entry.getProtocol().isBlank() ? entry.getProtocol() :
            "Unknown Protocol");

        GridPane signal = grid();
        add(signal, "Status", entry.getStatus() != null ? entry.getStatus().toString() : null);
        add(signal, "Confidence", entry.getConfidence() > 0 ? Math.round(entry.getConfidence() * 100) + "%" : null);
        add(signal, "Channel Type", entry.getChannelType());
        add(signal, "Vendors", entry.getVendors());
        add(signal, "Activity", Math.round(entry.getDutyCycle() * 100) + "%");
        add(signal, "Peak SNR", Double.isNaN(entry.getPeakSnrDb()) ? null :
            SurveyView.DB.format(entry.getPeakSnrDb()) + " dB");
        add(signal, "Bandwidth", entry.getBandwidth() > 0 ? SurveyView.KHZ.format(entry.getBandwidth() / 1E3) +
            " kHz" : null);
        add(signal, "First Seen", time(entry.getFirstSeen()));
        add(signal, "Last Seen", time(entry.getLastSeen()));
        add(signal, "Dwells", String.valueOf(entry.getObservations()));
        add(signal, "Analyses", entry.getAnalyses() + (entry.getMissedAnalyses() > 0 ? " (off during " +
            entry.getMissedAnalyses() + ")" : ""));
        add(signal, "Last Analyzed", time(entry.getLastAnalyzed()));

        //What the analyses found so far of a signal that they couldn't identify
        if(entry.getStatus() != SurveyEntry.Status.IDENTIFIED && !entry.getEvidence().isEmpty())
        {
            add(signal, "Partial Evidence", entry.getEvidence().stream()
                .sorted(Comparator.comparingDouble(SurveyEvidence::getScore).reversed()).map(SurveyEvidence::toString)
                .collect(Collectors.joining(", ")));
        }

        section("Signal", signal);

        Node referenceGraphic = mReference.createGraphic(entry);

        if(referenceGraphic != null)
        {
            VBox reference = new VBox(4, referenceGraphic);
            String description = mReference.getDescription(entry);

            if(description != null && !description.isBlank())
            {
                reference.getChildren().add(wrapping(description));
            }

            section("Radio Reference", reference);
        }

        if(!entry.getDetails().isEmpty())
        {
            GridPane details = grid();

            for(Map.Entry<String,String> detail: entry.getDetails().entrySet())
            {
                add(details, detail.getKey(), detail.getValue());
            }

            section("Details", details);
        }

        list("Signaling", entry.getSignaling());
        list("Heuristics", entry.getHeuristics());

        if(!entry.getRecordings().isEmpty())
        {
            VBox recordings = new VBox(6);

            for(SurveyRecording recording: entry.getRecordings())
            {
                Label type = new Label(recording.type() + " - " + time(recording.start()));
                type.setStyle("-fx-font-weight: bold;");
                Label path = wrapping(recording.path());
                path.setOpacity(0.8);
                recordings.getChildren().add(new VBox(1, type, path));
            }

            section("Recordings", recordings);
        }

        //An inventory that saw no opcodes shows an empty table
        if(entry.isOpcodeInventory() || !entry.getOpcodes().isEmpty())
        {
            section("Opcode Inventory", opcodes(entry.getOpcodes()));
        }
    }

    /**
     * Table of the opcode inventory: vendor, message and opcode, the decoder's name for the opcode, and the count
     */
    private static GridPane opcodes(List<OpcodeCount> opcodes)
    {
        GridPane grid = new GridPane();
        grid.getProperties().put(TABLE, Boolean.TRUE);
        grid.setHgap(8);
        grid.setVgap(2);
        grid.setStyle("-fx-font-size: 0.9em;");
        //The vendor and count keep their width and the name wraps
        ColumnConstraints vendor = new ColumnConstraints();
        vendor.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints opcode = new ColumnConstraints();
        ColumnConstraints name = new ColumnConstraints();
        name.setHgrow(Priority.ALWAYS);
        name.setFillWidth(true);
        ColumnConstraints count = new ColumnConstraints();
        count.setMinWidth(Region.USE_PREF_SIZE);
        count.setHalignment(HPos.RIGHT);
        grid.getColumnConstraints().addAll(vendor, opcode, name, count);

        List<Label> header = List.of(new Label("Vendor"), new Label("Opcode"), new Label("Name"),
            new Label("Count"));

        for(Label label: header)
        {
            label.setMinWidth(Region.USE_PREF_SIZE);
            label.setStyle("-fx-font-weight: bold;");
            label.setOpacity(0.7);
        }

        grid.addRow(0, header.toArray(new Node[0]));

        for(OpcodeCount opcodeCount: opcodes)
        {
            Label vendorLabel = new Label(opcodeCount.getVendorLabel());
            vendorLabel.setMinWidth(Region.USE_PREF_SIZE);
            Label opcodeLabel = wrapping(opcodeCount.getOpcodeLabel());
            //Underscores to spaces, so that the decoder's long names wrap
            Label nameLabel = wrapping(opcodeCount.name() != null ? opcodeCount.name().replace('_', ' ') : "");

            if(OpcodeCount.UNKNOWN.equals(opcodeCount.name()))
            {
                nameLabel.setOpacity(0.7);
            }

            Label countLabel = new Label(String.valueOf(opcodeCount.count()));
            countLabel.setMinWidth(Region.USE_PREF_SIZE);

            for(Label label: List.of(vendorLabel, opcodeLabel, nameLabel, countLabel))
            {
                GridPane.setValignment(label, VPos.TOP);
            }

            grid.addRow(grid.getRowCount(), vendorLabel, opcodeLabel, nameLabel, countLabel);
        }

        return grid;
    }

    /**
     * Text of everything the panel shows, in the order shown: the title, then each section's heading with its
     * name/value rows and lines indented under it
     */
    String getCopyText()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(mTitle.getText());

        if(mSubtitle.getText() != null && !mSubtitle.getText().isBlank())
        {
            sb.append(" - ").append(mSubtitle.getText());
        }

        sb.append("\n");

        for(Node section: mContent.getChildren())
        {
            sb.append("\n");

            if(section instanceof Pane pane && !pane.getChildren().isEmpty())
            {
                List<Node> children = pane.getChildren();
                appendText(children.get(0), sb, "");

                for(int x = 1; x < children.size(); x++)
                {
                    appendText(children.get(x), sb, "  ");
                }
            }
            else
            {
                appendText(section, sb, "");
            }
        }

        return sb.toString();
    }

    /**
     * Appends the text of the node and the nodes under it, a line each.  A grid's rows are one line each, as
     * name: value.
     */
    private static void appendText(Node node, StringBuilder sb, String indent)
    {
        if(node instanceof GridPane grid)
        {
            Map<Integer,List<String>> rows = new TreeMap<>();

            for(Node child: grid.getChildren())
            {
                Integer row = GridPane.getRowIndex(child);
                String text = child instanceof Labeled labeled ? labeled.getText() : null;

                if(text != null && !text.isBlank())
                {
                    rows.computeIfAbsent(row != null ? row : 0, r -> new ArrayList<>()).add(text);
                }
            }

            String separator = grid.getProperties().containsKey(TABLE) ? "\t" : ": ";

            for(List<String> cells: rows.values())
            {
                sb.append(indent).append(String.join(separator, cells)).append("\n");
            }
        }
        else if(node instanceof Labeled labeled)
        {
            if(labeled.getText() != null && !labeled.getText().isBlank())
            {
                sb.append(indent).append(labeled.getText()).append("\n");
            }
        }
        else if(node instanceof Parent parent)
        {
            for(Node child: parent.getChildrenUnmodifiable())
            {
                appendText(child, sb, indent);
            }
        }
    }

    private void section(String title, Node content)
    {
        Label heading = new Label(title);
        heading.setStyle("-fx-font-weight: bold;");
        heading.setOpacity(0.7);
        mContent.getChildren().add(new VBox(3, heading, content));
    }

    private void list(String title, List<String> items)
    {
        if(items.isEmpty())
        {
            return;
        }

        VBox box = new VBox(3);

        for(String item: items)
        {
            box.getChildren().add(wrapping("\u2022 " + item));
        }

        section(title, box);
    }

    private static GridPane grid()
    {
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(2);
        ColumnConstraints name = new ColumnConstraints(NAME_WIDTH);
        ColumnConstraints value = new ColumnConstraints();
        value.setHgrow(Priority.ALWAYS);
        value.setFillWidth(true);
        grid.getColumnConstraints().addAll(name, value);
        return grid;
    }

    /**
     * Adds a row to the grid, when the value isn't blank
     */
    private static void add(GridPane grid, String name, String value)
    {
        if(value == null || value.isBlank())
        {
            return;
        }

        Label nameLabel = new Label(name);
        nameLabel.setOpacity(0.7);
        nameLabel.setWrapText(true);
        Label valueLabel = wrapping(value);
        //Names line up with the first line of a wrapped value
        GridPane.setValignment(nameLabel, VPos.TOP);
        GridPane.setValignment(valueLabel, VPos.TOP);
        grid.addRow(grid.getRowCount(), nameLabel, valueLabel);
    }

    private static Label wrapping(String text)
    {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    private static String time(long millis)
    {
        return millis > 0 ? SurveyView.TIME.format(Instant.ofEpochMilli(millis)) : null;
    }
}
