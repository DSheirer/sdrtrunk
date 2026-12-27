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
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.real.IRealBufferListener;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Candidate whose decoder decodes the 8 kHz FM demodulated audio that the analyzer shares among its audio candidates,
 * e.g. MPT-1327, LTR or MDC-1200.
 */
public class AudioCandidate extends ProtocolCandidate
{
    private final Supplier<Decoder> mDecoderSupplier;
    private final Predicate<IMessage> mValidator;
    private Decoder mDecoder;
    private Listener<float[]> mAudioListener;

    /**
     * Constructs an instance
     * @param name of the candidate
     * @param group of the candidate
     * @param confidenceCount of valid messages for a 95% score
     * @param decoderSupplier that creates the decoder, which must be a real buffer listener
     * @param validator of the messages that count as valid evidence, or null to use the message's valid flag
     * @param extractor of protocol details, or null
     */
    public AudioCandidate(String name, CandidateGroup group, double confidenceCount, Supplier<Decoder> decoderSupplier,
                          Predicate<IMessage> validator, BiConsumer<IMessage,ProtocolDetails> extractor)
    {
        super(name, group, confidenceCount, extractor);
        mDecoderSupplier = decoderSupplier;
        mValidator = validator;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        Decoder decoder = mDecoderSupplier.get();

        if(!(decoder instanceof IRealBufferListener bufferListener))
        {
            throw new IllegalArgumentException("Decoder [" + decoder.getDecoderType() + "] doesn't decode audio");
        }

        decoder.setMessageListener(this::receiveMessage);
        decoder.start();
        mDecoder = decoder;
        mAudioListener = bufferListener.getBufferListener();
    }

    @Override
    protected boolean isValid(IMessage message)
    {
        return mValidator != null ? mValidator.test(message) : super.isValid(message);
    }

    @Override
    protected void processAudio(float[] audio)
    {
        if(mAudioListener != null)
        {
            mAudioListener.receive(audio);
        }
    }

    @Override
    public void stop()
    {
        if(mDecoder != null)
        {
            mDecoder.stop();
            mDecoder.removeMessageListener();
            mDecoder = null;
            mAudioListener = null;
        }
    }
}
