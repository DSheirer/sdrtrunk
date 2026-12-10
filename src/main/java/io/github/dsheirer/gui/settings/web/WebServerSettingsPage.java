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

package io.github.dsheirer.gui.settings.web;

import io.github.dsheirer.gui.map.MapView;
import io.github.dsheirer.gui.settings.SettingsPage;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.SettingsSection;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.web.WebServerSettings;
import io.github.dsheirer.web.WebServer;
import io.github.dsheirer.web.WebServerStatus;
import io.github.dsheirer.web.auth.TrustedProxies;
import io.github.dsheirer.web.tls.SelfSignedCertificate;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.FileChooser;
import org.controlsfx.control.ToggleSwitch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Web server settings: enable, listen address and port, TLS keystore, session timeout, and the server status with the
 * initial administrator's one-time password.
 */
public class WebServerSettingsPage extends SettingsPage
{
    private static final Logger LOGGER = LoggerFactory.getLogger(WebServerSettingsPage.class);
    private static final String ADDRESS_LOCAL = "This computer only (127.0.0.1)";
    private static final String ADDRESS_ALL = "All network interfaces (0.0.0.0)";

    private final WebServerSettings mWebSettings;
    private final WebServer mWebServer;
    private final Label mStatusLabel = new Label();
    private final Hyperlink mStatusLink = new Hyperlink();
    private final TextField mInitialPasswordField = new TextField();
    private final Label mInitialPasswordHelp = new Label();
    private final HBox mInitialPasswordBox = new HBox(6, mInitialPasswordField);

    /**
     * Constructs an instance
     * @param settings to edit
     * @param webServer for the status, or null when there isn't one
     */
    public WebServerSettingsPage(Settings settings, WebServer webServer)
    {
        super(SettingsPageType.WEB_SERVER, settings);
        mWebSettings = settings.getWebServerSettings();
        mWebServer = webServer;

        SettingsSection server = addSection("Server");
        ToggleSwitch enabled = new ToggleSwitch();
        enabled.setSelected(mWebSettings.isStoredEnabled());
        enabled.selectedProperty().addListener((observable, oldValue, selected) -> mWebSettings.setEnabled(selected));
        server.addRow("Enable the web server", enabled)
            .defaultValue(enabled.selectedProperty(), WebServerSettings.DEFAULT_ENABLED, enabled::setSelected)
            .help("Serves the web API, so browsers and scripts can use sdrtrunk.  Users sign in with accounts that " +
                "are stored in the call database.");

        ComboBox<String> address = createAddressComboBox();
        address.setPrefWidth(260);
        server.addRow("Listen on", address)
            .defaultValue(address.valueProperty(), ADDRESS_LOCAL, address::setValue)
            .help("'This computer only' is the safe choice.  To reach sdrtrunk from other computers, choose all " +
                "network interfaces or type an address, and turn on TLS or use a reverse proxy with TLS.");

        Spinner<Integer> port = new Spinner<>(WebServerSettings.MIN_PORT, WebServerSettings.MAX_PORT,
            mWebSettings.getStoredPort(), 1);
        port.setEditable(true);
        port.setPrefWidth(100);
        port.valueProperty().addListener((observable, oldValue, value) -> mWebSettings.setPort(value));
        server.addRow("Port", port)
            .defaultValue(port.valueProperty(), WebServerSettings.DEFAULT_PORT,
                value -> port.getValueFactory().setValue(value));

        Spinner<Integer> timeout = new Spinner<>(WebServerSettings.MIN_SESSION_TIMEOUT_MINUTES,
            WebServerSettings.MAX_SESSION_TIMEOUT_MINUTES, mWebSettings.getSessionTimeoutMinutes(), 5);
        timeout.setEditable(true);
        timeout.setPrefWidth(100);
        timeout.valueProperty().addListener((observable, oldValue, value) ->
            mWebSettings.setSessionTimeoutMinutes(value));
        HBox timeoutBox = new HBox(6, timeout, new Label("minutes"));
        timeoutBox.setAlignment(Pos.CENTER_RIGHT);
        server.addRow("Sign out browsers after", timeoutBox)
            .defaultValue(timeout.valueProperty(), WebServerSettings.DEFAULT_SESSION_TIMEOUT_MINUTES,
                value -> timeout.getValueFactory().setValue(value))
            .help("A browser session ends after this long without a request.");

        SettingsSection tls = addSection("HTTPS (TLS)");
        ToggleSwitch tlsEnabled = new ToggleSwitch();
        tlsEnabled.setSelected(mWebSettings.isTlsEnabled());
        tlsEnabled.selectedProperty().addListener((observable, oldValue, selected) ->
            mWebSettings.setTlsEnabled(selected));
        tls.addRow("Use HTTPS", tlsEnabled)
            .defaultValue(tlsEnabled.selectedProperty(), false, tlsEnabled::setSelected)
            .help("Encrypts passwords, cookies and data, and lets browsers on other devices play live audio, " +
                "which they only allow on secure pages.  Needs a PKCS12 keystore (.p12) with the server certificate " +
                "and private key: choose your own, or create one with Create Certificate.");

        TextField keystore = new TextField(mWebSettings.getTlsKeystorePath());
        keystore.setPrefColumnCount(24);
        keystore.setOnAction(event -> mWebSettings.setTlsKeystorePath(keystore.getText()));
        keystore.focusedProperty().addListener((observable, oldValue, focused) -> {
            if(!focused && !keystore.getText().equals(mWebSettings.getTlsKeystorePath()))
            {
                mWebSettings.setTlsKeystorePath(keystore.getText());
            }
        });
        Button browse = new Button("Browse...");
        browse.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Select the PKCS12 Keystore");
            chooser.getExtensionFilters().addAll(new FileChooser.ExtensionFilter("PKCS12 keystore",
                "*.p12", "*.pfx"), new FileChooser.ExtensionFilter("All files", "*.*"));
            File file = chooser.showOpenDialog(getScene().getWindow());

            if(file != null)
            {
                keystore.setText(file.getAbsolutePath());
                mWebSettings.setTlsKeystorePath(file.getAbsolutePath());
            }
        });
        PasswordField password = new PasswordField();
        Button create = new Button("Create Certificate...");
        create.setOnAction(event -> createCertificate(create, keystore, password, tlsEnabled));
        tls.addRow("Keystore file", keystore, browse, create)
            .help("Create Certificate makes a self-signed certificate for this computer's names and network " +
                "addresses, valid for 825 days.  Browsers warn about it until the device trusts it: install the .crt " +
                "file written beside the keystore, or accept the warning.  Browse to this computer's name ending " +
                "in .local, which keeps working when its address changes; the addresses in the certificate don't.");

        password.setText(mWebSettings.getTlsKeystorePassword());
        password.setPrefColumnCount(16);
        //A plain text twin of the password field, shown in place of it when unmasked so the password can be read and
        //copied (a PasswordField refuses copy and cut).
        TextField passwordPlain = new TextField();
        passwordPlain.setPrefColumnCount(16);
        passwordPlain.textProperty().bindBidirectional(password.textProperty());
        passwordPlain.setVisible(false);
        passwordPlain.setManaged(false);

        for(TextField field : new TextField[]{password, passwordPlain})
        {
            field.setOnAction(event -> mWebSettings.setTlsKeystorePassword(field.getText()));
            field.focusedProperty().addListener((observable, oldValue, focused) -> {
                if(!focused && !field.getText().equals(mWebSettings.getTlsKeystorePassword()))
                {
                    mWebSettings.setTlsKeystorePassword(field.getText());
                }
            });
        }

        ToggleButton showPassword = new ToggleButton("Show");
        showPassword.setTooltip(new Tooltip("Show or hide the keystore password"));
        showPassword.selectedProperty().addListener((observable, oldValue, show) -> {
            showPassword.setText(show ? "Hide" : "Show");
            passwordPlain.setVisible(show);
            passwordPlain.setManaged(show);
            password.setVisible(!show);
            password.setManaged(!show);
        });
        Button copyPassword = new Button("Copy");
        copyPassword.setTooltip(new Tooltip("Copy the keystore password to the clipboard"));
        copyPassword.disableProperty().bind(password.textProperty().isEmpty());
        copyPassword.setOnAction(event -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(password.getText());
            Clipboard.getSystemClipboard().setContent(content);
        });
        tls.addRow("Keystore password", password, passwordPlain, showPassword, copyPassword)
            .help("Stored in plain text in the Java preferences store, like the database password.  Devices that " +
                "import the keystore (.p12) ask for this password: use Show or Copy to get it.");

        SettingsSection proxy = addSection("Reverse Proxy");
        proxy.addHelp("Behind a reverse proxy, every request comes from the proxy's address.  List the proxy here so " +
            "that sdrtrunk uses the client address the proxy reports (X-Forwarded-For) for the sign-in limits, " +
            "sessions and audit log, and knows when the proxy serves HTTPS (X-Forwarded-Proto).  Leave it empty " +
            "when browsers connect to sdrtrunk directly: the headers are then ignored, because any client can send " +
            "them.");
        TextField proxies = new TextField(mWebSettings.getTrustedProxies());
        proxies.setPrefColumnCount(24);
        proxies.setPromptText("For example: 127.0.0.1, 10.0.0.0/8");
        Label proxiesError = new Label();
        proxiesError.getStyleClass().add("settings-error");
        proxiesError.setWrapText(true);
        proxiesError.setMaxWidth(420);
        proxiesError.setVisible(false);
        proxiesError.setManaged(false);
        Runnable applyProxies = () -> {
            String error = TrustedProxies.validate(proxies.getText());
            proxiesError.setText(error != null ? error : "");
            proxiesError.setVisible(error != null);
            proxiesError.setManaged(error != null);

            if(error == null)
            {
                mWebSettings.setTrustedProxies(proxies.getText());
                proxies.setText(mWebSettings.getTrustedProxies());
            }
        };
        proxies.setOnAction(event -> applyProxies.run());
        proxies.focusedProperty().addListener((observable, oldValue, focused) -> {
            if(!focused)
            {
                applyProxies.run();
            }
        });
        proxy.addRow("Trusted proxies", proxies)
            .defaultValue(proxies.textProperty(), "", value -> {
                proxies.setText(value);
                applyProxies.run();
            })
            .help("IP addresses or CIDR ranges, separated by commas.  Applies at once, without restarting the web " +
                "server.");
        proxy.addContent(proxiesError);

        SettingsSection mcp = addSection("AI Clients (MCP)");
        mcp.addHelp("The Model Context Protocol endpoint at /mcp lets AI clients such as Claude Code or Claude " +
            "Desktop read call history, events, channels, tuners and aliases.  A client signs in with an API token " +
            "and can do only what the token's permissions allow.");
        ToggleSwitch mcpEnabled = new ToggleSwitch();
        mcpEnabled.setSelected(mWebSettings.isStoredMcpEnabled());
        mcpEnabled.selectedProperty().addListener((observable, oldValue, selected) ->
            mWebSettings.setMcpEnabled(selected));
        mcp.addRow("Enable the MCP endpoint", mcpEnabled)
            .defaultValue(mcpEnabled.selectedProperty(), WebServerSettings.DEFAULT_MCP_ENABLED,
                mcpEnabled::setSelected)
            .help("Applies at once, without restarting the web server.  The tools are read-only.");

        SettingsSection status = addSection("Status");
        mStatusLabel.setWrapText(true);
        mStatusLabel.setMaxWidth(420);
        mStatusLink.setPadding(Insets.EMPTY);
        mStatusLink.setOnAction(event -> {
            MapView.browse(mStatusLink.getText());
            mStatusLink.setVisited(false);
        });
        showLink(null);
        HBox statusBox = new HBox(4, mStatusLabel, mStatusLink);
        statusBox.setAlignment(Pos.BASELINE_LEFT);
        status.addRow("Web server", statusBox);

        mInitialPasswordField.setEditable(false);
        mInitialPasswordField.setPrefColumnCount(20);
        mInitialPasswordHelp.setWrapText(true);
        status.addRow("Initial admin password", mInitialPasswordBox)
            .help("Sign in as 'admin' with this one-time password and choose a new password.  It is also in " +
                "the application log.");

        if(mWebSettings.hasOverrides())
        {
            status.addHelp("Launcher options (--web, --web-bind, --web-port, --web-mcp) override these settings until the " +
                "next start.");
        }

        if(mWebServer != null)
        {
            mWebServer.addStatusListener(serverStatus -> Platform.runLater(() -> showStatus(serverStatus)));
            showStatus(mWebServer.getStatus());
        }
        else
        {
            mStatusLabel.setText("Not available");
        }
    }

    private ComboBox<String> createAddressComboBox()
    {
        ComboBox<String> comboBox = new ComboBox<>();
        comboBox.getItems().addAll(ADDRESS_LOCAL, ADDRESS_ALL);
        comboBox.setEditable(true);
        HBox.setHgrow(comboBox, Priority.NEVER);
        String stored = mWebSettings.getStoredBindAddress();
        comboBox.setValue(toLabel(stored));
        comboBox.valueProperty().addListener((observable, oldValue, value) -> {
            String address = toAddress(value);

            if(address != null && !address.equals(mWebSettings.getStoredBindAddress()))
            {
                mWebSettings.setBindAddress(address);
            }
        });
        return comboBox;
    }

    /**
     * Creates a self-signed certificate keystore, in the application root folder unless the user chooses another
     * place, and uses it with a random password.
     */
    private void createCertificate(Button button, TextField keystore, PasswordField password, ToggleSwitch tlsEnabled)
    {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save the Certificate Keystore");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PKCS12 keystore", "*.p12"));
        Path folder = getSettings().getDirectorySettings().getDirectoryApplicationRoot();

        if(folder != null && Files.isDirectory(folder))
        {
            chooser.setInitialDirectory(folder.toFile());
        }

        chooser.setInitialFileName("web-certificate.p12");
        File file = chooser.showSaveDialog(getScene().getWindow());

        if(file == null)
        {
            return;
        }

        Path path = file.getName().contains(".") ? file.toPath() :
            file.toPath().resolveSibling(file.getName() + ".p12");
        button.setDisable(true);
        Thread.ofVirtual().name("web-certificate").start(() -> {
            try
            {
                SelfSignedCertificate.Created created = SelfSignedCertificate.create(path);
                Platform.runLater(() -> {
                    button.setDisable(false);
                    keystore.setText(created.keystore().toString());
                    password.setText(created.password());
                    mWebSettings.setTlsKeystorePath(created.keystore().toString());
                    mWebSettings.setTlsKeystorePassword(created.password());
                    showCreated(created, tlsEnabled);
                });
            }
            catch(Exception e)
            {
                LOGGER.error("Couldn't create the web server certificate [" + path + "]", e);
                Platform.runLater(() -> {
                    button.setDisable(false);
                    Alert alert = new Alert(Alert.AlertType.ERROR, e.getMessage() != null ? e.getMessage() :
                        e.toString(), ButtonType.OK);
                    alert.setTitle("Create Certificate");
                    alert.setHeaderText("The certificate wasn't created");
                    alert.initOwner(getScene().getWindow());
                    alert.showAndWait();
                });
            }
        });
    }

    private void showCreated(SelfSignedCertificate.Created created, ToggleSwitch tlsEnabled)
    {
        String text = "Keystore: " + created.keystore() + "\n" +
            "Certificate for devices to install: " + created.certificateFile() + "\n\n" +
            "Names: " + String.join(", ", created.names()) + "\n" +
            "Addresses: " + String.join(", ", created.addresses()) + "\n\n" +
            "SHA-256 fingerprint (compare with what a browser shows):\n" + created.fingerprint() + "\n\n" +
            created.names().stream().filter(name -> name.endsWith(".local")).findFirst()
                .map(name -> "From other devices, use https://" + name + ":" + mWebSettings.getStoredPort() +
                    "/ : the name keeps working when this computer's network address changes.\n\n").orElse("") +
            "The keystore password is filled in.  Browsers on other devices warn about the certificate until they " +
            "trust it: install the .crt file on the device, or accept the warning.";
        ButtonType useHttps = new ButtonType("Use HTTPS Now", ButtonBar.ButtonData.OK_DONE);
        Alert alert = tlsEnabled.isSelected() ? new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK) :
            new Alert(Alert.AlertType.INFORMATION, text, useHttps, ButtonType.CLOSE);
        alert.setTitle("Create Certificate");
        alert.setHeaderText("Created a certificate for HTTPS");
        alert.initOwner(getScene().getWindow());
        alert.getDialogPane().setMinWidth(560);
        alert.showAndWait().filter(button -> button == useHttps).ifPresent(button -> tlsEnabled.setSelected(true));
    }

    private static String toLabel(String address)
    {
        return switch(address)
        {
            case WebServerSettings.LOOPBACK_ADDRESS -> ADDRESS_LOCAL;
            case WebServerSettings.ALL_ADDRESSES -> ADDRESS_ALL;
            default -> address;
        };
    }

    private static String toAddress(String label)
    {
        if(label == null || label.isBlank())
        {
            return null;
        }

        return switch(label)
        {
            case ADDRESS_LOCAL -> WebServerSettings.LOOPBACK_ADDRESS;
            case ADDRESS_ALL -> WebServerSettings.ALL_ADDRESSES;
            default -> label.trim();
        };
    }

    private void showStatus(WebServerStatus status)
    {
        mStatusLabel.setText(switch(status.state())
        {
            case RUNNING -> status.url() != null ? "Running at" : "Running";
            case FAILED -> "Couldn't start: " + status.error();
            case STOPPED -> "Off";
        });
        showLink(status.state() == WebServerStatus.State.RUNNING ? status.url() : null);

        String initialPassword = mWebServer.getAccountService().getPendingInitialPassword().orElse(null);
        mInitialPasswordField.setText(initialPassword != null ? initialPassword : "");
        mInitialPasswordBox.setDisable(initialPassword == null);
        mInitialPasswordField.setPromptText(initialPassword == null ? "Already changed" : null);
    }

    /**
     * Shows the server's address as a link that opens it in the browser, or hides the link when url is null
     */
    private void showLink(String url)
    {
        mStatusLink.setText(url);
        mStatusLink.setVisible(url != null);
        mStatusLink.setManaged(url != null);
    }
}
