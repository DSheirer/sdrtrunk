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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A protocol or signaling decoder that the signal analyzer runs against the signal, with its score.
 *
 * The score grows with the number of valid messages, reaching 95% at the candidate's confidence count, the number of
 * valid messages that leaves little doubt that the signal carries the protocol.  Protocols with strong error checks
 * have small confidence counts, and protocols whose checks noise or other protocols can pass have larger ones.  The
 * score is reduced when valid messages are a small share of all messages, as when a decoder occasionally passes a
 * false decode in a stream of failures.
 *
 * Candidates are used by one processing thread.  The result is built on that thread for the analysis snapshots.
 */
public abstract class ProtocolCandidate
{
    private static final Logger mLog = LoggerFactory.getLogger(ProtocolCandidate.class);
    /**
     * Valid share of all messages at or above which the score isn't reduced
     */
    private static final double FULL_VALID_SHARE = 0.5;
    private final String mName;
    private final CandidateGroup mGroup;
    private final double mConfidenceCount;
    private final ProtocolDetails mDetails;
    private int mValidMessages;
    private int mInvalidMessages;
    private String mStatus;
    private String mFamily;
    private HeuristicResult.Heuristic mModulation;

    /**
     * Constructs an instance
     * @param name of the candidate
     * @param group of the candidate
     * @param confidenceCount of valid messages for a 95% score
     * @param extractor of protocol details, or null
     */
    protected ProtocolCandidate(String name, CandidateGroup group, double confidenceCount,
                                BiConsumer<IMessage,ProtocolDetails> extractor)
    {
        mName = name;
        mGroup = group;
        mConfidenceCount = confidenceCount;
        mDetails = new ProtocolDetails(extractor);
    }

    /**
     * Marks the candidate as a modulation variant of a protocol whose decoders all decode a strong signal of any of the
     * variants, e.g. P25 Phase 1 C4FM and LSM.  The analysis uses the modulation heuristic to choose between variants
     * that decode the signal.
     * @param family name of the protocol the variants share
     * @param modulation heuristic, FSK or PSK, that the variant's signal has
     * @return this candidate
     */
    public ProtocolCandidate setVariant(String family, HeuristicResult.Heuristic modulation)
    {
        mFamily = family;
        mModulation = modulation;
        return this;
    }

    /**
     * Protocol family of a modulation variant, or null
     */
    public String getFamily()
    {
        return mFamily;
    }

    /**
     * Modulation heuristic of a modulation variant, or null
     */
    public HeuristicResult.Heuristic getModulation()
    {
        return mModulation;
    }

    /**
     * Name of the candidate
     */
    public String getName()
    {
        return mName;
    }

    /**
     * Group of the candidate
     */
    public CandidateGroup getGroup()
    {
        return mGroup;
    }

    /**
     * Indicates if the candidate's decoder demodulates the complex samples itself, as the digital protocols do, rather
     * than decoding the FM demodulated audio.
     */
    public boolean isBaseband()
    {
        return false;
    }

    /**
     * Starts the candidate's decoder
     * @param sampleRate of the complex samples
     */
    public final void start(double sampleRate)
    {
        try
        {
            startDecoder(sampleRate);
        }
        catch(Throwable t)
        {
            fail("Not supported at " + Math.round(sampleRate) + " Hz", t);
        }
    }

    /**
     * Creates and starts the candidate's decoder
     * @param sampleRate of the complex samples
     * @throws Exception when the decoder doesn't support the sample rate
     */
    protected abstract void startDecoder(double sampleRate) throws Exception;

    /**
     * Stops the candidate's decoder
     */
    public abstract void stop();

    /**
     * Processes centered complex samples, for candidates that demodulate the signal themselves
     */
    public final void receive(ComplexSamples samples)
    {
        if(isRunning())
        {
            try
            {
                process(samples);
            }
            catch(Throwable t)
            {
                fail("Decoder error", t);
            }
        }
    }

    /**
     * Processes 8 kHz FM demodulated audio, for candidates that decode the audio
     */
    public final void receiveAudio(float[] audio)
    {
        if(isRunning())
        {
            try
            {
                processAudio(audio);
            }
            catch(Throwable t)
            {
                fail("Decoder error", t);
            }
        }
    }

    /**
     * Processes complex samples.  The default implementation ignores them.
     */
    protected void process(ComplexSamples samples)
    {
    }

    /**
     * Processes demodulated audio.  The default implementation ignores it.
     */
    protected void processAudio(float[] audio)
    {
    }

    /**
     * Indicates if the candidate is running, that is it hasn't failed.
     */
    public boolean isRunning()
    {
        return mStatus == null;
    }

    /**
     * Stops processing after the decoder fails
     */
    private void fail(String status, Throwable t)
    {
        mStatus = status;
        mLog.debug("Signal analyzer candidate [" + mName + "] stopped: " + status, t);

        try
        {
            stop();
        }
        catch(Throwable ignored)
        {
            //Already reported the failure
        }
    }

    /**
     * Counts a message from the candidate's decoder and collects the details of a valid message.  Sync loss messages
     * report unused bits and aren't counted.
     */
    protected void receiveMessage(IMessage message)
    {
        if(message == null || message instanceof SyncLossMessage)
        {
            return;
        }

        if(isValid(message))
        {
            mValidMessages++;
            mDetails.add(message);
        }
        else
        {
            mInvalidMessages++;
        }
    }

    /**
     * Indicates if a message counts as valid evidence of the candidate.  Override to apply candidate-specific rules.
     */
    protected boolean isValid(IMessage message)
    {
        return message.isValid();
    }

    /**
     * Details collected from the candidate's evidence
     */
    protected ProtocolDetails getDetails()
    {
        return mDetails;
    }

    /**
     * Counts a detection that isn't a message, e.g. from a tone detector, as valid evidence with a detail
     * @param label of the detail, or null for none
     * @param value of the detail
     */
    protected void receiveEvidence(String label, String value)
    {
        mValidMessages++;

        if(label != null && value != null)
        {
            mDetails.add(label, value);
        }
    }

    /**
     * Score from 0 to 1
     */
    public double getScore()
    {
        return getScore(mValidMessages, mInvalidMessages);
    }

    /**
     * Score from 0 to 1 for message counts
     * @param validMessages count
     * @param invalidMessages count
     */
    protected double getScore(int validMessages, int invalidMessages)
    {
        if(validMessages == 0)
        {
            return 0.0;
        }

        double score = 1.0 - Math.exp(-3.0 * validMessages / mConfidenceCount);
        double validShare = (double)validMessages / (validMessages + invalidMessages);

        if(validShare < FULL_VALID_SHARE)
        {
            score *= validShare / FULL_VALID_SHARE;
        }

        return score;
    }

    /**
     * Current result of the candidate
     */
    public CandidateResult getResult()
    {
        java.util.List<String> details = mDetails.getDetails();
        return new CandidateResult(mName, mGroup, getScore(), mValidMessages, mInvalidMessages,
            details.isEmpty() ? null : String.join(" \u00B7 ", details), mStatus,
            java.util.Collections.unmodifiableMap(mDetails.getDetailValues()), mDetails.getOpcodes());
    }
}
