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
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Candidate whose decoder demodulates the complex samples itself, e.g. DMR or P25.  The decoder applies its own channel
 * filter, as it does for a channel source that hasn't applied it.
 */
public class BasebandCandidate extends ProtocolCandidate
{
    private final Supplier<Decoder> mDecoderSupplier;
    private Decoder mDecoder;
    private Listener<ComplexSamples> mSamplesListener;

    /**
     * Constructs an instance
     * @param name of the candidate
     * @param confidenceCount of valid messages for a 95% score
     * @param decoderSupplier that creates the decoder, which must be a complex samples and source event listener
     * @param extractor of protocol details, or null
     */
    public BasebandCandidate(String name, double confidenceCount, Supplier<Decoder> decoderSupplier,
                             BiConsumer<IMessage,ProtocolDetails> extractor)
    {
        super(name, CandidateGroup.PROTOCOL, confidenceCount, extractor);
        mDecoderSupplier = decoderSupplier;
    }

    @Override
    public boolean isBaseband()
    {
        return true;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        Decoder decoder = mDecoderSupplier.get();

        if(!(decoder instanceof IComplexSamplesListener samplesListener) ||
           !(decoder instanceof ISourceEventListener sourceEventListener))
        {
            throw new IllegalArgumentException("Decoder [" + decoder.getDecoderType() +
                "] doesn't demodulate complex samples");
        }

        decoder.setMessageListener(this::receiveMessage);
        sourceEventListener.getSourceEventListener().receive(SourceEvent.sampleRateChange(sampleRate));
        decoder.start();
        mDecoder = decoder;
        mSamplesListener = samplesListener.getComplexSamplesListener();
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        if(mSamplesListener != null)
        {
            mSamplesListener.receive(samples);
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
            mSamplesListener = null;
        }
    }
}
