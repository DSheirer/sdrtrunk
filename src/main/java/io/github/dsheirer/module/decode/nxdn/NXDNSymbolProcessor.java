package io.github.dsheirer.module.decode.nxdn;

import io.github.dsheirer.dsp.c4fm.C4FMMessageFramer;
import io.github.dsheirer.dsp.c4fm.C4FMSymbolProcessor;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.nxdn.layer1.sync.NXDNSyncDetectorFactory;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;

/**
 * NXDN implementation of the symbol processor.
 */
public class NXDNSymbolProcessor extends C4FMSymbolProcessor
{
    private static final int MAX_MESSAGE_DIBIT_LENGTH = 192;
    private static final int EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT = 192 * 3;
    private static final int EQUALIZER_SKIP_TRAINING_FRAME_COUNT = 10;
    //Equalizer span in symbols (14x T/2 taps).  Testing against NXDN recordings: 7 yields the most valid messages on
    //low SNR and mistuned recordings compared to the default sync-length span of 9 symbols.
    private static final int EQUALIZER_SYMBOL_LENGTH = 7;
    private static final float SYNC_THRESHOLD_DETECTED = 37;
    private static final float SYNC_THRESHOLD_OPTIMIZED = 40;
    private static final float SYNC_THRESHOLD_EQUALIZED = 40;
    //Some transmitters are under-deviated: an NXDN96 repeater sample measures ~1800 Hz outer symbol deviation
    //instead of 2400 Hz.  The 10 symbol sync pattern score scales with the sample gain, so at the nominal gain that
    //signal never reaches the sync detection threshold.  While there is no sync, the initial gain alternates between
    //nominal and boosted each inactivity period, and the gain can then rise for transmitters down to 2/3 of nominal
    //deviation (NXDN96: 1600 Hz, NXDN48: 700 Hz).  A fixed boosted initial gain cost valid messages on a nominal
    //deviation recording with a large frequency error.
    private static final double GAIN_MINIMUM_FACTOR = 0.9;
    private static final double GAIN_MAXIMUM_FACTOR = 1.5;
    private static final double GAIN_INITIAL_FACTOR_BOOSTED = 1.25;
    //Five frames without a sync detection: resets the gain so that a bad detection between transmissions can't leave
    //the gain too low to detect the next transmission, and alternates the initial gain.
    private static final int SYNC_INACTIVITY_TIMEOUT_SYMBOLS = MAX_MESSAGE_DIBIT_LENGTH * 5;
    private boolean mGainBoosted = false;
    private final TransmissionMode mTransmissionMode;

    /**
     * Constructs an instance
     *
     * @param feedbackDecoder parent decoder
     * @param messageFramer to receive symbol decisions (dibits) and sync notifications.
     * @param transmissionMode to determine the symbol rate and symbol deviation.
     */
    public NXDNSymbolProcessor(FeedbackDecoder feedbackDecoder, C4FMMessageFramer messageFramer,
                               TransmissionMode transmissionMode)
    {
        super(feedbackDecoder, messageFramer, NXDNSyncDetectorFactory.getStandardDetector(),
                NXDNSyncDetectorFactory.getStandardDetector());
        mTransmissionMode = transmissionMode;
    }

    @Override
    public boolean isDynamicBalanceTrackingRequired()
    {
        return true;
    }

    @Override
    public int getMaxMessageDibitLength()
    {
        return MAX_MESSAGE_DIBIT_LENGTH;
    }

    @Override
    public int getEqualizerTrainingPeriodDurationSymbolCount()
    {
        return EQUALIZER_TRAINING_PERIOD_SYMBOL_COUNT;
    }

    @Override
    public int getEqualizerSymbolLength()
    {
        return EQUALIZER_SYMBOL_LENGTH;
    }

    @Override
    public int getEqualizerSkipTrainingFrameCount()
    {
        return EQUALIZER_SKIP_TRAINING_FRAME_COUNT;
    }

    @Override
    public int getSymbolRate()
    {
        return mTransmissionMode.getSymbolRate();
    }

    @Override
    public double getOuterSymbolDeviation()
    {
        return mTransmissionMode.getOuterSymbolDeviation();
    }

    @Override
    protected int getSyncInactivityTimeoutSymbolCount()
    {
        return SYNC_INACTIVITY_TIMEOUT_SYMBOLS;
    }

    @Override
    protected boolean isSyncInactivityTimeoutRepeating()
    {
        return true;
    }

    /**
     * Alternates the initial gain between nominal and boosted and resets the sample gain to it.
     */
    @Override
    protected void syncInactivityTimeout()
    {
        mGainBoosted = !mGainBoosted;
        resetBalance();
    }

    @Override
    public double getSampleGainInitialFactor()
    {
        return mGainBoosted ? GAIN_INITIAL_FACTOR_BOOSTED : 1.0;
    }

    @Override
    public double getSampleGainMinimumFactor()
    {
        return GAIN_MINIMUM_FACTOR;
    }

    @Override
    public double getSampleGainMaximumFactor()
    {
        return GAIN_MAXIMUM_FACTOR;
    }

    @Override
    public float getSyncThresholdDetected()
    {
        return SYNC_THRESHOLD_DETECTED;
    }

    @Override
    public float getSyncThresholdOptimized()
    {
        return SYNC_THRESHOLD_OPTIMIZED;
    }

    @Override
    public float getSyncThresholdEqualized()
    {
        return SYNC_THRESHOLD_EQUALIZED;
    }
}
