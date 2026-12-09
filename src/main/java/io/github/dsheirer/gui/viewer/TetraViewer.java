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

package io.github.dsheirer.gui.viewer;

import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.tetra.TetraDecoderState;
import io.github.dsheirer.module.decode.tetra.TetraMessageProcessor;
import io.github.dsheirer.module.decode.tetra.TetraNetworkState;
import io.github.dsheirer.module.decode.tetra.phy.TetraBitStreamFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMessageFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.record.binary.BinaryReader;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.util.ThreadPool;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TablePosition;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Callback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * TETRA viewer panel for demodulated bit stream (.bits) recordings, with a top level filter for each of the four
 * timeslots
 */
public class TetraViewer extends VBox
{
    private static final Logger mLog = LoggerFactory.getLogger(TetraViewer.class);
    private static final int TIMESLOT_COUNT = 4;
    private static final KeyCodeCombination KEY_CODE_COPY = new KeyCodeCombination(KeyCode.C, KeyCombination.CONTROL_ANY);
    private Button mSelectFileButton;
    private Label mSelectedFileLabel;
    private TableView<MessagePackage> mMessagePackageTableView;
    private final ObservableList<MessagePackage> mMessagePackages = FXCollections.observableArrayList();
    private final FilteredList<MessagePackage> mFilteredMessagePackages = new FilteredList<>(mMessagePackages);
    private final CheckBox[] mShowTimeslot = new CheckBox[TIMESLOT_COUNT];
    private ComboBox<TetraMode> mModeComboBox;
    private TextField mSearchText;
    private TextField mFindText;
    private Button mFindButton;
    private Button mFindNextButton;
    private ProgressIndicator mLoadingIndicator;
    private MessagePackageViewer mMessagePackageViewer;

    public TetraViewer()
    {
        setPadding(new Insets(5));
        setSpacing(5);

        HBox fileBox = new HBox();
        fileBox.setMaxWidth(Double.MAX_VALUE);
        fileBox.setAlignment(Pos.CENTER_LEFT);
        fileBox.setSpacing(5);
        getSelectedFileLabel().setAlignment(Pos.BASELINE_CENTER);

        HBox.setHgrow(getSelectFileButton(), Priority.NEVER);
        HBox.setHgrow(getSelectedFileLabel(), Priority.ALWAYS);

        HBox modeBox = new HBox(5, new Label("Mode:"), getModeComboBox());
        modeBox.setAlignment(Pos.CENTER_RIGHT);
        modeBox.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(modeBox, Priority.ALWAYS);

        fileBox.getChildren().addAll(getSelectFileButton(), getSelectedFileLabel(), modeBox);

        HBox filterBox = new HBox();
        filterBox.setMaxWidth(Double.MAX_VALUE);
        filterBox.setAlignment(Pos.BASELINE_CENTER);
        filterBox.setSpacing(5);

        Label showLabel = new Label("Show:");
        HBox.setMargin(showLabel, new Insets(0,0,0,15));
        Label searchLabel = new Label("Message Filter:");
        HBox.setMargin(searchLabel, new Insets(0,0,0,15));
        Label findLabel = new Label("Find:");

        HBox.setHgrow(getFindText(), Priority.ALWAYS);
        HBox.setHgrow(getSearchText(), Priority.ALWAYS);

        filterBox.getChildren().addAll(findLabel, getFindText(), getFindButton(), getFindNextButton(), searchLabel,
                getSearchText(), showLabel);

        for(int timeslot = 1; timeslot <= TIMESLOT_COUNT; timeslot++)
        {
            filterBox.getChildren().add(getShowTimeslot(timeslot));
        }

        VBox.setVgrow(fileBox, Priority.NEVER);
        VBox.setVgrow(filterBox, Priority.NEVER);
        VBox.setVgrow(getMessagePackageTableView(), Priority.ALWAYS);
        VBox.setVgrow(getMessagePackageViewer(), Priority.NEVER);

        getChildren().addAll(fileBox, filterBox, getMessagePackageTableView(), getMessagePackageViewer());
    }

    /**
     * Spinny loading icon to show over the message table view
     */
    private ProgressIndicator getLoadingIndicator()
    {
        if(mLoadingIndicator == null)
        {
            mLoadingIndicator = new ProgressIndicator();
            mLoadingIndicator.setProgress(-1);
            mLoadingIndicator.setVisible(false);
        }

        return mLoadingIndicator;
    }

    /**
     * Processes the recording file and loads the content into the viewer
     * @param file containing a .bits recording of demodulated TETRA data.
     */
    private void load(File file)
    {
        if(file != null && file.exists())
        {
            mMessagePackages.clear();
            getLoadingIndicator().setVisible(true);
            getSelectedFileLabel().setText("Loading ...");
            final TetraMode mode = getModeComboBox().getValue();

            ThreadPool.CACHED.submit(() ->
            {
                List<MessagePackage> messagePackages = load(file.toPath(), mode);

                Platform.runLater(() -> {
                    getLoadingIndicator().setVisible(false);
                    getSelectedFileLabel().setText(file.getName());
                    mMessagePackages.addAll(messagePackages);
                    getMessagePackageTableView().scrollTo(0);
                });
            });
        }
    }

    /**
     * Decodes a .bits recording into message packages that combine each message with the decode events and decoder
     * state events that it produced.
     * @param path to the recording
     * @param mode of the recording
     * @return message packages
     */
    static List<MessagePackage> load(Path path, TetraMode mode)
    {
        List<MessagePackage> messagePackages = new ArrayList<>();
        TetraMessageFramer messageFramer = new TetraMessageFramer();
        messageFramer.setMode(mode);
        TetraMessageProcessor messageProcessor = new TetraMessageProcessor(messageFramer);
        messageFramer.setListener(messageProcessor);
        TetraBitStreamFramer bitStreamFramer = new TetraBitStreamFramer(messageFramer, mode);
        bitStreamFramer.setStartTimestamp(System.currentTimeMillis());
        MessagePackager messagePackager = new MessagePackager();
        TetraNetworkState networkState = new TetraNetworkState();
        TetraDecoderState[] decoderStates = new TetraDecoderState[TIMESLOT_COUNT];
        ChannelStateTracker channelStateTracker = ChannelStateTracker.multiChannel(1, 2, 3, 4);

        for(int x = 0; x < TIMESLOT_COUNT; x++)
        {
            TetraDecoderState decoderState = new TetraDecoderState(x + 1, networkState);
            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            decoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(messagePackager::add);
            broadcaster.addListener(channelStateTracker);
            decoderState.addDecodeEventListener(messagePackager::add);
            decoderState.start();
            decoderStates[x] = decoderState;
        }

        messageProcessor.setMessageListener(message -> {
            //Add the initial message to the packager so that it can be combined with any decoder state events.
            messagePackager.add(message);

            channelStateTracker.update(message.getTimestamp());

            if(message instanceof SyncLossMessage)
            {
                for(TetraDecoderState decoderState: decoderStates)
                {
                    decoderState.receive(message);
                }
            }
            else if(message.getTimeslot() >= 1 && message.getTimeslot() <= TIMESLOT_COUNT)
            {
                decoderStates[message.getTimeslot() - 1].receive(message);
            }

            //Collect the packaged message with events
            MessagePackage messagePackage = messagePackager.getMessageWithEvents();
            messagePackage.setChannelState(channelStateTracker.getState(message.getTimeslot()));
            messagePackages.add(messagePackage);
        });

        try(BinaryReader reader = new BinaryReader(path, 200))
        {
            while(reader.hasNext())
            {
                bitStreamFramer.receive(reader.next());
            }

            bitStreamFramer.flush();
        }
        catch(Exception ioe)
        {
            mLog.error("Error loading TETRA bit stream recording: " + path, ioe);
        }

        return messagePackages;
    }

    /**
     * Updates the filter(s) applies to the list of messages
     */
    private void updateFilters()
    {
        //Messages that don't belong to a timeslot (ie sync loss) are always shown
        Predicate<MessagePackage> timeslotPredicate = message -> message.getTimeslot() < 1 ||
                message.getTimeslot() > TIMESLOT_COUNT || getShowTimeslot(message.getTimeslot()).isSelected();

        String filterText = getSearchText().getText();

        if(filterText == null || filterText.isEmpty())
        {
            mFilteredMessagePackages.setPredicate(timeslotPredicate);
        }
        else
        {
            Predicate<MessagePackage> textPredicate = message -> message.toString().toLowerCase().contains(filterText.toLowerCase());
            mFilteredMessagePackages.setPredicate(timeslotPredicate.and(textPredicate));
        }
    }

    /**
     * Finds and selects the first row containing the text argument.
     * @param text to search for.
     */
    private void find(String text)
    {
        if(text != null && !text.isEmpty())
        {
            for(MessagePackage messagePackage: mFilteredMessagePackages)
            {
                if(messagePackage.toString().toLowerCase().contains(text.toLowerCase()))
                {
                    getMessagePackageTableView().getSelectionModel().select(messagePackage);
                    getMessagePackageTableView().scrollTo(messagePackage);
                    return;
                }
            }
        }
    }

    /**
     * Finds and selects the first row containing the text argument, after the currently selected row.
     * @param text to search for.
     */
    private void findNext(String text)
    {
        if(text != null && !text.isEmpty())
        {
            MessagePackage selected = getMessagePackageTableView().getSelectionModel().getSelectedItem();

            if(selected == null)
            {
                find(text);
                return;
            }

            int row = mFilteredMessagePackages.indexOf(selected);

            for(int x = row + 1; x < mFilteredMessagePackages.size(); x++)
            {
                if(x < mFilteredMessagePackages.size())
                {
                    MessagePackage messagePackage = mFilteredMessagePackages.get(x);

                    if(messagePackage.toString().toLowerCase().contains(text.toLowerCase()))
                    {
                        getMessagePackageTableView().getSelectionModel().select(messagePackage);
                        getMessagePackageTableView().scrollTo(messagePackage);
                        return;
                    }
                }
            }
        }
    }

    private MessagePackageViewer getMessagePackageViewer()
    {
        if(mMessagePackageViewer == null)
        {
            mMessagePackageViewer = new MessagePackageViewer();
            mMessagePackageViewer.setMaxWidth(Double.MAX_VALUE);

            //Register for table selection events to display the selected value.
            getMessagePackageTableView().getSelectionModel().selectedItemProperty()
                    .addListener((observable, oldValue, newValue) -> getMessagePackageViewer().set(newValue));
        }

        return mMessagePackageViewer;
    }

    /**
     * List view control with TETRA message packages
     */
    private TableView<MessagePackage> getMessagePackageTableView()
    {
        if(mMessagePackageTableView == null)
        {
            mMessagePackageTableView = new TableView<>();
            mMessagePackageTableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
            mMessagePackageTableView.setPlaceholder(getLoadingIndicator());
            SortedList<MessagePackage> sortedList = new SortedList<>(mFilteredMessagePackages);
            sortedList.comparatorProperty().bind(mMessagePackageTableView.comparatorProperty());
            mMessagePackageTableView.setItems(sortedList);

            mMessagePackageTableView.setOnKeyPressed(event ->
            {
                if(KEY_CODE_COPY.match(event))
                {
                    final Set<Integer> rows = new TreeSet<>();
                    for (final TablePosition tablePosition : mMessagePackageTableView.getSelectionModel().getSelectedCells())
                    {
                        rows.add(tablePosition.getRow());
                    }

                    final StringBuilder sb = new StringBuilder();
                    boolean firstRow = true;
                    for (final Integer row : rows)
                    {
                        if(firstRow)
                        {
                            firstRow = false;
                        }
                        else
                        {
                            sb.append('\n');
                        }

                        boolean firstCol = true;

                        for (final TableColumn<?, ?> column : mMessagePackageTableView.getColumns())
                        {
                            if(firstCol)
                            {
                                firstCol = false;
                            }
                            else
                            {
                                sb.append('\t');
                            }

                            final Object cellData = column.getCellData(row);
                            sb.append(cellData == null ? "" : cellData.toString());
                        }
                    }
                    final ClipboardContent clipboardContent = new ClipboardContent();
                    clipboardContent.putString(sb.toString());
                    Clipboard.getSystemClipboard().setContent(clipboardContent);
                }
            });

            TableColumn timestampColumn = new TableColumn();
            timestampColumn.setPrefWidth(110);
            timestampColumn.setText("Time");
            timestampColumn.setCellValueFactory(new PropertyValueFactory<>("timestamp"));

            TableColumn timeslotColumn = new TableColumn();
            timeslotColumn.setPrefWidth(35);
            timeslotColumn.setText("TS");
            timeslotColumn.setCellValueFactory(new PropertyValueFactory<>("timeslot"));

            TableColumn<MessagePackage,State> stateColumn = ChannelStateColumn.create();

            TableColumn validColumn = new TableColumn();
            validColumn.setPrefWidth(50);
            validColumn.setText("Valid");
            validColumn.setCellValueFactory(new PropertyValueFactory<>("valid"));

            TableColumn messageColumn = new TableColumn();
            messageColumn.setPrefWidth(1000);
            messageColumn.setText("Message");
            messageColumn.setCellValueFactory((Callback<TableColumn.CellDataFeatures, ObservableValue>) param -> {
                SimpleStringProperty property = new SimpleStringProperty();
                if(param.getValue() instanceof MessagePackage messagePackage)
                {
                    property.set(messagePackage.getMessage().toString());
                }

                return property;
            });

            TableColumn decodeEventCountColumn = new TableColumn();
            decodeEventCountColumn.setPrefWidth(50);
            decodeEventCountColumn.setText("Events");
            decodeEventCountColumn.setCellValueFactory(new PropertyValueFactory<>("decodeEventCount"));

            TableColumn decoderStateEventCountColumn = new TableColumn();
            decoderStateEventCountColumn.setPrefWidth(50);
            decoderStateEventCountColumn.setText("States");
            decoderStateEventCountColumn.setCellValueFactory(new PropertyValueFactory<>("decoderStateEventCount"));

            TableColumn channelStartCountColumn = new TableColumn();
            channelStartCountColumn.setPrefWidth(50);
            channelStartCountColumn.setText("Starts");
            channelStartCountColumn.setCellValueFactory(new PropertyValueFactory<>("channelStartProcessingRequestCount"));

            mMessagePackageTableView.getColumns().addAll(timestampColumn, validColumn, timeslotColumn, stateColumn,
                    messageColumn, decodeEventCountColumn, decoderStateEventCountColumn, channelStartCountColumn);
        }

        return mMessagePackageTableView;
    }

    /**
     * File selection button
     * @return button
     */
    private Button getSelectFileButton()
    {
        if(mSelectFileButton == null)
        {
            mSelectFileButton = new Button("Select ...");
            mSelectFileButton.onActionProperty().set(event -> {
                FileChooser fileChooser = new FileChooser();
                FileChooser.ExtensionFilter f1 = new FileChooser.ExtensionFilter("Demodulated Bitstream Recording (*.bits)", "*.bits");
                FileChooser.ExtensionFilter f2 = new FileChooser.ExtensionFilter("All Files *.*", "*.*");
                fileChooser.getExtensionFilters().addAll(f1, f2);
                fileChooser.setSelectedExtensionFilter(f1);
                fileChooser.setTitle("Select TETRA .bits Recording");
                String lastDirectory = Setting.VIEWER_TETRA_LAST_DIRECTORY.get(null);
                if(lastDirectory != null)
                {
                    File file = new File(lastDirectory);
                    if(file.exists() && file.isDirectory())
                    {
                        fileChooser.setInitialDirectory(file);
                    }
                }
                File selected = fileChooser.showOpenDialog(getScene().getWindow());

                if(selected != null)
                {
                    Setting.VIEWER_TETRA_LAST_DIRECTORY.put(selected.getParent());
                    load(selected);
                }
            });
        }

        return mSelectFileButton;
    }

    /**
     * Selected file path label.
     */
    private Label getSelectedFileLabel()
    {
        if(mSelectedFileLabel == null)
        {
            mSelectedFileLabel = new Label(" ");
        }

        return mSelectedFileLabel;
    }

    /**
     * Check box to apply filter to show/hide the messages of a timeslot
     * @param timeslot 1 - 4
     * @return check box control
     */
    private CheckBox getShowTimeslot(int timeslot)
    {
        if(mShowTimeslot[timeslot - 1] == null)
        {
            CheckBox checkBox = new CheckBox("TS" + timeslot);
            checkBox.setSelected(true);
            checkBox.setOnAction(event -> updateFilters());
            mShowTimeslot[timeslot - 1] = checkBox;
        }

        return mShowTimeslot[timeslot - 1];
    }

    /**
     * Selects the operating mode that the recording was made with
     */
    private ComboBox<TetraMode> getModeComboBox()
    {
        if(mModeComboBox == null)
        {
            mModeComboBox = new ComboBox<>();
            mModeComboBox.getItems().addAll(TetraMode.values());
            mModeComboBox.setValue(TetraMode.TMO);
        }

        return mModeComboBox;
    }

    /**
     * Search text filter box
     * @return text control for entering search text
     */
    private TextField getSearchText()
    {
        if(mSearchText == null)
        {
            mSearchText = new TextField();
            mSearchText.textProperty().addListener((observable, oldValue, newValue) -> updateFilters());
        }

        return mSearchText;
    }

    /**
     * Text box for find text
     */
    private TextField getFindText()
    {
        if(mFindText == null)
        {
            mFindText = new TextField();
            mFindText.setOnKeyPressed(event -> {
                if(event.getCode().equals(KeyCode.ENTER))
                {
                    getFindButton().fire();
                }
            });
            mFindText.textProperty().addListener((observable, oldValue, newValue) -> updateFilters());
        }

        return mFindText;
    }

    /**
     * Find button to search for the text in the find text box.
     * @return button
     */
    private Button getFindButton()
    {
        if(mFindButton == null)
        {
            mFindButton = new Button("Find");
            mFindButton.setOnAction(event -> find(getFindText().getText()));
        }

        return mFindButton;
    }

    /**
     * Find next button to search for the text in the find text box.
     * @return button
     */
    private Button getFindNextButton()
    {
        if(mFindNextButton == null)
        {
            mFindNextButton = new Button("Next");
            mFindNextButton.setOnAction(event -> findNext(getFindText().getText()));
        }

        return mFindNextButton;
    }
}
