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

import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.gui.table.TableColumnWidthMonitor;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.util.ThreadPool;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.DoubleConsumer;
import java.util.function.Predicate;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TablePosition;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base message recording viewer panel for a protocol.  Loads a demodulated bitstream (.bits) recording or a channel
 * baseband (.wav, raw I/Q) recording, demodulating the baseband recording with the protocol's decoder, and shows the
 * decoded messages with the events that each message produced.
 *
 * Provides: file selection, drag and drop, reload, load progress with cancel, load errors, export of the messages
 * (CSV or text) and of the bitstream demodulated from a baseband recording (.bits), the option to show the messages
 * decoded by the live decoder for a baseband recording, find, message text filter, timeslot filters, and the message
 * table and message details.
 *
 * Subclasses provide the RecordingProcessor for each load and may add protocol settings controls.
 */
public abstract class RecordingViewer extends VBox
{
    private static final Logger mLog = LoggerFactory.getLogger(RecordingViewer.class);
    private static final KeyCodeCombination KEY_CODE_COPY = new KeyCodeCombination(KeyCode.C, KeyCombination.CONTROL_ANY);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
        .withZone(ZoneId.systemDefault());
    private static final String ERROR_STYLE = "-fx-text-fill: #d64541;";
    private static final int MAXIMUM_PASSES = 4;

    private final String mProtocol;
    private final Setting mLastDirectorySetting;
    private final int[] mTimeslots;
    private Setting mLastFileSetting;
    private final ObservableList<MessagePackage> mMessagePackages = FXCollections.observableArrayList();
    private final FilteredList<MessagePackage> mFilteredMessagePackages = new FilteredList<>(mMessagePackages);
    private final List<CheckBox> mTimeslotCheckBoxes = new ArrayList<>();
    private final HBox mSettingsBox = new HBox(5);
    private Button mSelectFileButton;
    private Button mReloadButton;
    private MenuButton mExportButton;
    private MenuItem mExportBitstreamMenuItem;
    private Label mStatusLabel;
    private ProgressBar mProgressBar;
    private Button mCancelButton;
    private CheckBox mUseDecoderMessagesCheckBox;
    private TableView<MessagePackage> mMessagePackageTableView;
    private TextField mSearchText;
    private TextField mFindText;
    private Button mFindButton;
    private Button mFindNextButton;
    private ProgressIndicator mLoadingIndicator;
    private MessagePackageViewer mMessagePackageViewer;
    private File mLoadedFile;
    private byte[] mBitstream = new byte[0];
    private volatile RecordingReader mCurrentReader;
    private volatile boolean mCancelRequested = false;
    private boolean mLoading = false;

    /**
     * Constructs an instance
     * @param protocol name for display
     * @param lastDirectorySetting to remember the directory of the last selected recording
     * @param timeslots that can be filtered, or none for a protocol without timeslots.  Messages with a timeslot
     * that's not in this list are always shown.
     */
    protected RecordingViewer(String protocol, Setting lastDirectorySetting, int... timeslots)
    {
        mProtocol = protocol;
        mLastDirectorySetting = lastDirectorySetting;
        mTimeslots = timeslots;

        setPadding(new Insets(5));
        setSpacing(5);

        HBox fileBox = new HBox(5);
        fileBox.setMaxWidth(Double.MAX_VALUE);
        fileBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(getStatusLabel(), Priority.ALWAYS);
        getStatusLabel().setMaxWidth(Double.MAX_VALUE);
        //The status label truncates a long status rather than squeezing the buttons
        getStatusLabel().setMinWidth(0);
        getSelectFileButton().setMinWidth(Region.USE_PREF_SIZE);
        getReloadButton().setMinWidth(Region.USE_PREF_SIZE);
        getExportButton().setMinWidth(Region.USE_PREF_SIZE);
        getCancelButton().setMinWidth(Region.USE_PREF_SIZE);
        getProgressBar().setMinWidth(Region.USE_PREF_SIZE);
        fileBox.getChildren().addAll(getSelectFileButton(), getReloadButton(), getExportButton(), getStatusLabel(),
            getProgressBar(), getCancelButton());

        mSettingsBox.setAlignment(Pos.CENTER_LEFT);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        mSettingsBox.getChildren().addAll(spacer, getUseDecoderMessagesCheckBox());

        HBox filterBox = new HBox(5);
        filterBox.setMaxWidth(Double.MAX_VALUE);
        filterBox.setAlignment(Pos.BASELINE_CENTER);

        Label searchLabel = new Label("Message Filter:");
        HBox.setMargin(searchLabel, new Insets(0, 0, 0, 15));
        Label findLabel = new Label("Find:");
        HBox.setHgrow(getFindText(), Priority.ALWAYS);
        HBox.setHgrow(getSearchText(), Priority.ALWAYS);
        filterBox.getChildren().addAll(findLabel, getFindText(), getFindButton(), getFindNextButton(), searchLabel,
            getSearchText());

        if(timeslots.length > 0)
        {
            Label showLabel = new Label("Show:");
            HBox.setMargin(showLabel, new Insets(0, 0, 0, 15));
            filterBox.getChildren().add(showLabel);

            for(int timeslot : timeslots)
            {
                CheckBox checkBox = new CheckBox("TS" + timeslot);
                checkBox.setSelected(true);
                checkBox.setOnAction(event -> updateFilters());
                mTimeslotCheckBoxes.add(checkBox);
                filterBox.getChildren().add(checkBox);
            }
        }

        VBox.setVgrow(getMessagePackageTableView(), Priority.ALWAYS);
        VBox.setVgrow(getMessagePackageViewer(), Priority.NEVER);
        getChildren().addAll(fileBox, mSettingsBox, filterBox, getMessagePackageTableView(), getMessagePackageViewer());

        //Drag and drop a recording file onto the viewer to load it
        setOnDragOver(this::dragOver);
        setOnDragDropped(this::dragDropped);
    }

    /**
     * Creates the processor for a load of the recording file, capturing the current protocol settings.  Invoked on the
     * JavaFX application thread.
     * @param file to load
     * @return processor
     */
    protected abstract RecordingProcessor createProcessor(File file);

    /**
     * Adds protocol settings controls to the settings row.
     * @param nodes to add
     */
    protected void addSettings(Node... nodes)
    {
        //Insert ahead of the spacer and the decoder messages check box
        mSettingsBox.getChildren().addAll(mSettingsBox.getChildren().size() - 2, List.of(nodes));
    }

    /**
     * Sets an optional setting to remember the file name of the last selected recording, used as the initial file
     * name in the file chooser.
     */
    protected void setLastFileSetting(Setting setting)
    {
        mLastFileSetting = setting;
    }

    /**
     * Protocol name
     */
    protected String getProtocol()
    {
        return mProtocol;
    }

    /**
     * Currently loaded recording file or null.
     */
    protected File getLoadedFile()
    {
        return mLoadedFile;
    }

    /**
     * Reloads the currently loaded recording with the current settings.
     */
    protected void reload()
    {
        if(mLoadedFile != null)
        {
            load(mLoadedFile);
        }
    }

    /**
     * Loads the recording file into the viewer, processing it off of the JavaFX application thread.
     * @param file to load
     */
    public void load(File file)
    {
        if(mLoading || file == null)
        {
            return;
        }

        if(!file.exists())
        {
            showError(file.getName() + " - file not found", null);
            return;
        }

        mLoading = true;
        mCancelRequested = false;
        mLoadedFile = file;
        mBitstream = new byte[0];
        mMessagePackages.clear();
        updateControls();
        getLoadingIndicator().setVisible(true);
        getProgressBar().setProgress(0);
        setStatus("Loading " + file.getName() + (RecordingReader.isBaseband(file) ? " (demodulating) ..." : " ..."));

        RecordingProcessor first = createProcessor(file);
        boolean useDecoderMessages = getUseDecoderMessagesCheckBox().isSelected();

        ThreadPool.CACHED.submit(() -> {
            RecordingProcessor.Result result = RecordingProcessor.processPasses(first, useDecoderMessages,
                MAXIMUM_PASSES, new RecordingProcessor.PassMonitor()
                {
                    @Override
                    public boolean isCancelled()
                    {
                        return mCancelRequested;
                    }

                    @Override
                    public void readerChanged(RecordingReader reader)
                    {
                        mCurrentReader = reader;
                    }

                    @Override
                    public DoubleConsumer getProgressListener(int pass)
                    {
                        return new ProgressUpdater(pass);
                    }
                });

            if(result.error() != null)
            {
                mLog.error("Error loading " + mProtocol + " recording: " + file, result.error());
            }

            Platform.runLater(() -> loadComplete(file, result.processor(), result.status(), result.error()));
        });
    }

    /**
     * Updates the viewer with the results of a load.
     */
    private void loadComplete(File file, RecordingProcessor processor, String processorStatus, Throwable error)
    {
        mLoading = false;
        mBitstream = processor.getBitstream();
        mMessagePackages.addAll(processor.getMessagePackages());
        getLoadingIndicator().setVisible(false);
        updateControls();

        if(!mMessagePackages.isEmpty())
        {
            getMessagePackageTableView().scrollTo(0);
        }

        loadCompleted(processor);

        if(error != null)
        {
            String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
            showError(file.getName() + " - error: " + message, error);
            return;
        }

        long valid = processor.getMessagePackages().stream().filter(MessagePackage::isValid).count();
        StringBuilder sb = new StringBuilder();
        sb.append(file.getName());

        if(mCancelRequested)
        {
            sb.append(" - CANCELLED");
        }

        sb.append(" - ").append(processor.getMessagePackages().size()).append(" messages (").append(valid)
            .append(" valid)");

        if(processor.isUsedDecoderMessages())
        {
            sb.append(" from the live decoder");
        }

        if(processorStatus != null)
        {
            sb.append(" - ").append(processorStatus);
        }

        setStatus(sb.toString());
    }

    /**
     * Invoked on the JavaFX application thread when a load completes, with the processor whose messages are shown.
     * @param processor for the load
     */
    protected void loadCompleted(RecordingProcessor processor)
    {
    }

    /**
     * Sets the status label text in the normal style.
     */
    private void setStatus(String status)
    {
        getStatusLabel().setStyle(null);
        getStatusLabel().setText(status);
        getStatusLabel().setTooltip(new Tooltip(mLoadedFile != null ? mLoadedFile.getAbsolutePath() : status));
    }

    /**
     * Shows the error in the status label.
     */
    private void showError(String error, Throwable throwable)
    {
        getStatusLabel().setStyle(ERROR_STYLE);
        getStatusLabel().setText(error);
        getStatusLabel().setTooltip(new Tooltip(throwable != null && throwable.getCause() != null ?
            error + "\n" + throwable.getCause() : error));
    }

    /**
     * Updates the enabled state of the controls for the loading state.
     */
    private void updateControls()
    {
        getSelectFileButton().setDisable(mLoading);
        getReloadButton().setDisable(mLoading || mLoadedFile == null);
        getExportButton().setDisable(mLoading || mMessagePackages.isEmpty() && mBitstream.length == 0);
        mExportBitstreamMenuItem.setDisable(mBitstream.length == 0);
        getProgressBar().setVisible(mLoading);
        getCancelButton().setVisible(mLoading);
    }

    /**
     * Throttled progress updates on the JavaFX application thread.
     */
    private class ProgressUpdater implements DoubleConsumer
    {
        private final int mPass;
        private int mLastPercent = -1;

        ProgressUpdater(int pass)
        {
            mPass = pass;
        }

        @Override
        public void accept(double progress)
        {
            int percent = (int)(progress * 100);

            if(percent != mLastPercent)
            {
                mLastPercent = percent;
                Platform.runLater(() -> {
                    getProgressBar().setProgress(progress);

                    if(mPass > 1 && mLoadedFile != null)
                    {
                        getStatusLabel().setText("Loading " + mLoadedFile.getName() + " (pass " + mPass + ") ...");
                    }
                });
            }
        }
    }

    /**
     * Accepts a single dragged file.
     */
    private void dragOver(DragEvent event)
    {
        if(!mLoading && event.getDragboard().hasFiles() && event.getDragboard().getFiles().size() == 1)
        {
            event.acceptTransferModes(TransferMode.COPY);
        }

        event.consume();
    }

    /**
     * Loads a dropped file.
     */
    private void dragDropped(DragEvent event)
    {
        boolean success = false;

        if(!mLoading && event.getDragboard().hasFiles() && event.getDragboard().getFiles().size() == 1)
        {
            File file = event.getDragboard().getFiles().getFirst();

            if(file.isFile())
            {
                rememberFile(file);
                load(file);
                success = true;
            }
        }

        event.setDropCompleted(success);
        event.consume();
    }

    /**
     * Remembers the directory (and optionally the name) of the selected file.
     */
    private void rememberFile(File file)
    {
        if(mLastDirectorySetting != null && file.getParent() != null)
        {
            mLastDirectorySetting.put(file.getParent());
        }

        if(mLastFileSetting != null)
        {
            mLastFileSetting.put(file.getName());
        }
    }

    /**
     * Updates the filter(s) applied to the list of messages
     */
    private void updateFilters()
    {
        Predicate<MessagePackage> predicate = this::isTimeslotShown;
        String filterText = getSearchText().getText();

        if(filterText != null && !filterText.isEmpty())
        {
            String lower = filterText.toLowerCase();
            predicate = predicate.and(message -> message.toString().toLowerCase().contains(lower));
        }

        mFilteredMessagePackages.setPredicate(predicate);
    }

    /**
     * Indicates if the message's timeslot is shown by the timeslot filter.  Messages with a timeslot that isn't
     * filtered are always shown.
     */
    private boolean isTimeslotShown(MessagePackage messagePackage)
    {
        for(int x = 0; x < mTimeslots.length; x++)
        {
            if(mTimeslots[x] == messagePackage.getTimeslot())
            {
                return mTimeslotCheckBoxes.get(x).isSelected();
            }
        }

        return true;
    }

    /**
     * Finds and selects the first row at or after the start index containing the text argument.
     * @param text to search for.
     * @param start index
     */
    private void find(String text, int start)
    {
        if(text != null && !text.isEmpty())
        {
            String lower = text.toLowerCase();
            List<MessagePackage> items = getMessagePackageTableView().getItems();

            for(int x = Math.max(0, start); x < items.size(); x++)
            {
                MessagePackage messagePackage = items.get(x);

                if(messagePackage.toString().toLowerCase().contains(lower))
                {
                    getMessagePackageTableView().getSelectionModel().clearAndSelect(x);
                    getMessagePackageTableView().scrollTo(x);
                    return;
                }
            }
        }
    }

    /**
     * Finds and selects the first row containing the text, after the currently selected row.
     */
    private void findNext(String text)
    {
        find(text, getMessagePackageTableView().getSelectionModel().getSelectedIndex() + 1);
    }

    /**
     * Exports the messages shown in the table (filtered and sorted) to a CSV file.
     */
    private void exportCsv()
    {
        File file = chooseExportFile("Export Messages (CSV)", "CSV File (*.csv)", "*.csv", ".csv");

        if(file != null)
        {
            try(PrintWriter writer = new PrintWriter(Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)))
            {
                writer.println("Time,Bit Counter,Elapsed,Valid,Timeslot,State,Message,Events,States,Starts,Audio");

                for(MessagePackage mp : getMessagePackageTableView().getItems())
                {
                    writer.println(String.join(",", DATE_TIME_FORMATTER.format(Instant.ofEpochMilli(mp.getTimestamp())),
                        String.valueOf(mp.getBitCounter()), String.valueOf(mp.getElapsed()),
                        String.valueOf(mp.isValid()), String.valueOf(mp.getTimeslot()),
                        mp.getChannelState() != null ? mp.getChannelState().name() : "",
                        csv(mp.toString()), String.valueOf(mp.getDecodeEventCount()),
                        String.valueOf(mp.getDecoderStateEventCount()),
                        String.valueOf(mp.getChannelStartProcessingRequestCount()),
                        String.valueOf(mp.getAudioSegmentCount())));
                }

                setStatus("Exported " + getMessagePackageTableView().getItems().size() + " messages to " + file.getName());
            }
            catch(IOException ioe)
            {
                showError("Error exporting messages to " + file.getName() + ": " + ioe.getMessage(), ioe);
            }
        }
    }

    /**
     * Exports the messages shown in the table (filtered and sorted) to a text file, one message per line.
     */
    private void exportText()
    {
        File file = chooseExportFile("Export Messages (Text)", "Text File (*.txt)", "*.txt", ".txt");

        if(file != null)
        {
            try(PrintWriter writer = new PrintWriter(Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)))
            {
                if(mLoadedFile != null)
                {
                    writer.println(mProtocol + " messages from " + mLoadedFile.getAbsolutePath());
                }

                for(MessagePackage mp : getMessagePackageTableView().getItems())
                {
                    writer.println(DATE_TIME_FORMATTER.format(Instant.ofEpochMilli(mp.getTimestamp())) + " TS" +
                        mp.getTimeslot() + (mp.isValid() ? " " : " INVALID ") + mp);
                }

                setStatus("Exported " + getMessagePackageTableView().getItems().size() + " messages to " + file.getName());
            }
            catch(IOException ioe)
            {
                showError("Error exporting messages to " + file.getName() + ": " + ioe.getMessage(), ioe);
            }
        }
    }

    /**
     * Saves the bitstream demodulated from a baseband recording as a .bits recording.
     */
    private void exportBitstream()
    {
        File file = chooseExportFile("Save Demodulated Bitstream", "Demodulated Bitstream Recording (*.bits)",
            "*.bits", ".bits");

        if(file != null)
        {
            try
            {
                Files.write(file.toPath(), mBitstream);
                setStatus("Saved " + mBitstream.length + " bytes of demodulated bitstream to " + file.getName());
            }
            catch(IOException ioe)
            {
                showError("Error saving bitstream to " + file.getName() + ": " + ioe.getMessage(), ioe);
            }
        }
    }

    /**
     * Shows a save file chooser in the directory of the loaded recording, with an initial file name from the
     * recording's file name.
     */
    private File chooseExportFile(String title, String description, String pattern, String extension)
    {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(title);
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(description, pattern));

        if(mLoadedFile != null)
        {
            if(mLoadedFile.getParentFile() != null && mLoadedFile.getParentFile().isDirectory())
            {
                fileChooser.setInitialDirectory(mLoadedFile.getParentFile());
            }

            String name = mLoadedFile.getName();
            int dot = name.lastIndexOf('.');
            fileChooser.setInitialFileName((dot > 0 ? name.substring(0, dot) : name) + extension);
        }

        return fileChooser.showSaveDialog(getScene().getWindow());
    }

    /**
     * Quotes a value for a CSV file.
     */
    private static String csv(String value)
    {
        return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\"";
    }

    /**
     * Copies the selected rows to the clipboard as tab separated values.
     */
    private void copySelectedRows()
    {
        final Set<Integer> rows = new TreeSet<>();
        for(final TablePosition<?,?> tablePosition : getMessagePackageTableView().getSelectionModel().getSelectedCells())
        {
            rows.add(tablePosition.getRow());
        }

        final StringBuilder sb = new StringBuilder();
        boolean firstRow = true;

        for(final Integer row : rows)
        {
            if(!firstRow)
            {
                sb.append('\n');
            }

            firstRow = false;
            boolean firstCol = true;

            for(final TableColumn<MessagePackage, ?> column : getMessagePackageTableView().getColumns())
            {
                if(!firstCol)
                {
                    sb.append('\t');
                }

                firstCol = false;
                Object cellData = column.getCellData(row);

                if(column.getUserData() == TIME_FORMATTER && cellData instanceof Long timestamp)
                {
                    cellData = DATE_TIME_FORMATTER.format(Instant.ofEpochMilli(timestamp));
                }

                sb.append(cellData == null ? "" : cellData.toString());
            }
        }

        final ClipboardContent clipboardContent = new ClipboardContent();
        clipboardContent.putString(sb.toString());
        Clipboard.getSystemClipboard().setContent(clipboardContent);
    }

    /**
     * Message details for the selected message
     */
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
     * Message table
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

            mMessagePackageTableView.setOnKeyPressed(event -> {
                if(KEY_CODE_COPY.match(event))
                {
                    copySelectedRows();
                }
            });

            TableColumn<MessagePackage,Long> timestampColumn = new TableColumn<>("Time");
            timestampColumn.setPrefWidth(95);
            timestampColumn.setUserData(TIME_FORMATTER);
            timestampColumn.setCellValueFactory(param -> new ReadOnlyObjectWrapper<>(param.getValue().getTimestamp()));
            timestampColumn.setCellFactory(column -> new TableCell<>()
            {
                @Override
                protected void updateItem(Long item, boolean empty)
                {
                    super.updateItem(item, empty);

                    if(empty || item == null)
                    {
                        setText(null);
                        setTooltip(null);
                    }
                    else
                    {
                        Instant instant = Instant.ofEpochMilli(item);
                        setText(TIME_FORMATTER.format(instant));
                        setTooltip(new Tooltip(DATE_TIME_FORMATTER.format(instant)));
                    }
                }
            });

            TableColumn<MessagePackage,Integer> bitCounterColumn = new TableColumn<>("Bit Counter");
            bitCounterColumn.setPrefWidth(85);
            bitCounterColumn.setCellValueFactory(new PropertyValueFactory<>("bitCounter"));

            TableColumn<MessagePackage,Integer> elapsedColumn = new TableColumn<>("Elapsed");
            elapsedColumn.setPrefWidth(65);
            elapsedColumn.setCellValueFactory(new PropertyValueFactory<>("elapsed"));

            TableColumn<MessagePackage,Boolean> validColumn = new TableColumn<>("Valid");
            validColumn.setPrefWidth(50);
            validColumn.setCellValueFactory(new PropertyValueFactory<>("valid"));

            TableColumn<MessagePackage,Integer> timeslotColumn = new TableColumn<>("TS");
            timeslotColumn.setPrefWidth(35);
            timeslotColumn.setCellValueFactory(new PropertyValueFactory<>("timeslot"));

            TableColumn<MessagePackage,State> stateColumn = ChannelStateColumn.create();

            TableColumn<MessagePackage,String> messageColumn = new TableColumn<>("Message");
            messageColumn.setPrefWidth(900);
            messageColumn.setCellValueFactory(param -> new SimpleStringProperty(param.getValue().toString()));

            TableColumn<MessagePackage,Integer> decodeEventCountColumn = new TableColumn<>("Events");
            decodeEventCountColumn.setPrefWidth(50);
            decodeEventCountColumn.setCellValueFactory(new PropertyValueFactory<>("decodeEventCount"));

            TableColumn<MessagePackage,Integer> decoderStateEventCountColumn = new TableColumn<>("States");
            decoderStateEventCountColumn.setPrefWidth(50);
            decoderStateEventCountColumn.setCellValueFactory(new PropertyValueFactory<>("decoderStateEventCount"));

            TableColumn<MessagePackage,Integer> channelStartCountColumn = new TableColumn<>("Starts");
            channelStartCountColumn.setPrefWidth(50);
            channelStartCountColumn.setCellValueFactory(new PropertyValueFactory<>("channelStartProcessingRequestCount"));

            TableColumn<MessagePackage,Integer> audioSegmentCountColumn = new TableColumn<>("Audio");
            audioSegmentCountColumn.setPrefWidth(50);
            audioSegmentCountColumn.setCellValueFactory(new PropertyValueFactory<>("audioSegmentCount"));

            mMessagePackageTableView.getColumns().addAll(List.of(timestampColumn, bitCounterColumn, elapsedColumn,
                validColumn, timeslotColumn, stateColumn, messageColumn, decodeEventCountColumn,
                decoderStateEventCountColumn, channelStartCountColumn, audioSegmentCountColumn));
            TableColumnWidthMonitor.monitor(mMessagePackageTableView, "viewer.message");
        }

        return mMessagePackageTableView;
    }

    /**
     * File selection button
     */
    private Button getSelectFileButton()
    {
        if(mSelectFileButton == null)
        {
            mSelectFileButton = new Button("Select ...");
            mSelectFileButton.setTooltip(new Tooltip("Select a recording, or drag and drop a recording onto the viewer"));
            mSelectFileButton.setOnAction(event -> {
                FileChooser fileChooser = new FileChooser();
                RecordingReader.addExtensionFilters(fileChooser);
                fileChooser.setTitle("Select " + mProtocol + " Bitstream (.bits) or Baseband (.wav, raw I/Q) Recording");
                String lastDirectory = mLastDirectorySetting != null ? mLastDirectorySetting.get(null) : null;

                if(lastDirectory != null)
                {
                    File directory = new File(lastDirectory);

                    if(directory.exists() && directory.isDirectory())
                    {
                        fileChooser.setInitialDirectory(directory);

                        String lastFile = mLastFileSetting != null ? mLastFileSetting.get(null) : null;

                        if(lastFile != null)
                        {
                            fileChooser.setInitialFileName(lastFile);
                        }
                    }
                }

                File selected = fileChooser.showOpenDialog(getScene().getWindow());

                if(selected != null)
                {
                    rememberFile(selected);
                    load(selected);
                }
            });
        }

        return mSelectFileButton;
    }

    /**
     * Reloads the current recording with the current settings.
     */
    private Button getReloadButton()
    {
        if(mReloadButton == null)
        {
            mReloadButton = new Button("Reload");
            mReloadButton.setTooltip(new Tooltip("Reload the recording with the current settings"));
            mReloadButton.setDisable(true);
            mReloadButton.setOnAction(event -> reload());
        }

        return mReloadButton;
    }

    /**
     * Export menu
     */
    private MenuButton getExportButton()
    {
        if(mExportButton == null)
        {
            MenuItem csv = new MenuItem("Messages (CSV) ...");
            csv.setOnAction(event -> exportCsv());
            MenuItem text = new MenuItem("Messages (Text) ...");
            text.setOnAction(event -> exportText());
            mExportBitstreamMenuItem = new MenuItem("Demodulated Bitstream (.bits) ...");
            mExportBitstreamMenuItem.setOnAction(event -> exportBitstream());
            mExportBitstreamMenuItem.setDisable(true);
            mExportButton = new MenuButton("Export", null, csv, text, mExportBitstreamMenuItem);
            mExportButton.setTooltip(new Tooltip("Export the messages shown in the table (filtered and sorted), or " +
                "save the bitstream demodulated from a baseband recording"));
            mExportButton.setDisable(true);
        }

        return mExportButton;
    }

    /**
     * Loaded file and load status label.
     */
    private Label getStatusLabel()
    {
        if(mStatusLabel == null)
        {
            mStatusLabel = new Label(" ");
            mStatusLabel.setAlignment(Pos.CENTER_LEFT);
        }

        return mStatusLabel;
    }

    /**
     * Load progress
     */
    private ProgressBar getProgressBar()
    {
        if(mProgressBar == null)
        {
            mProgressBar = new ProgressBar(0);
            mProgressBar.setPrefWidth(150);
            mProgressBar.setVisible(false);
            mProgressBar.managedProperty().bind(mProgressBar.visibleProperty());
        }

        return mProgressBar;
    }

    /**
     * Cancels the load in progress, keeping the messages decoded up to that point.
     */
    private Button getCancelButton()
    {
        if(mCancelButton == null)
        {
            mCancelButton = new Button("Cancel");
            mCancelButton.setVisible(false);
            mCancelButton.managedProperty().bind(mCancelButton.visibleProperty());
            mCancelButton.setOnAction(event -> {
                mCancelRequested = true;
                RecordingReader reader = mCurrentReader;

                if(reader != null)
                {
                    reader.cancel();
                }
            });
        }

        return mCancelButton;
    }

    /**
     * Option to show the messages decoded by the decoder that demodulates a baseband recording.
     */
    private CheckBox getUseDecoderMessagesCheckBox()
    {
        if(mUseDecoderMessagesCheckBox == null)
        {
            mUseDecoderMessagesCheckBox = new CheckBox("Baseband: Show Live Decoder Messages");
            mUseDecoderMessagesCheckBox.setTooltip(new Tooltip("For a baseband (.wav, raw I/Q) recording, show the " +
                "messages decoded by the decoder that demodulates the recording, as the application decodes them, " +
                "instead of framing the demodulated bitstream (the same as a .bits recording).  Not used for a " +
                ".bits recording."));
        }

        return mUseDecoderMessagesCheckBox;
    }

    /**
     * Search text filter box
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
                    getFindNextButton().fire();
                }
            });
        }

        return mFindText;
    }

    /**
     * Find button to select the first message containing the find text.
     */
    private Button getFindButton()
    {
        if(mFindButton == null)
        {
            mFindButton = new Button("Find");
            mFindButton.setOnAction(event -> find(getFindText().getText(), 0));
        }

        return mFindButton;
    }

    /**
     * Find next button to select the next message containing the find text.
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
}
