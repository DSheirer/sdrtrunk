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

package io.github.dsheirer.module.survey;

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.EDACSFlavor;
import io.github.dsheirer.util.ThreadPool;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Live survey results, backed by the survey folder's results file.  Every change is written to the file shortly after
 * it happens, so the file always holds the survey as the table shows it, and a reload reads the same results.
 *
 * Thread safe.  Listeners receive copies, on the thread that made the change.
 */
public class SurveyModel
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyModel.class);
    private static final long SAVE_DELAY_MILLIS = 2000;
    /**
     * Least frequency difference for two detections to be different signals
     */
    private static final long MATCH_TOLERANCE_HZ = 3000;
    /**
     * Signals this close are on the same channel frequency
     */
    private static final long SAME_CHANNEL_HZ = 500;

    /**
     * Narrowest channel spacing of the trunking protocols that send their data on FM audio.  The FM sidebands of the
     * data show as separate peaks within one channel, and each peak's analysis decodes the channel.
     */
    private static final long FM_DATA_CHANNEL_HZ = 12500;
    static final java.util.Set<String> FM_DATA_PROTOCOLS = java.util.Set.of("LTR", "LTR-Net", "MPT-1327",
        "Passport");
    /**
     * Share of the two signals' combined width within which their centers overlap enough to be one signal.  Adjacent
     * channels, e.g. 11 kHz wide signals 12.5 kHz apart, stay apart.
     */
    private static final double OVERLAP_SHARE = 0.4;
    /**
     * Widest signal width used for overlap, so a wide detection of several adjacent signals doesn't absorb them
     */
    private static final double OVERLAP_MAXIMUM_WIDTH = 25000.0;

    /**
     * Distances between two signals at which one may be measured in place of the other: further apart than two sightings
     * of one signal, and near enough to share an analysis channel
     */
    private static final long NEIGHBOR_MINIMUM_HZ = 6000;
    private static final long NEIGHBOR_MAXIMUM_HZ = 30000;

    private static final long SEARCH_RADIUS = Math.max(Math.max(FM_DATA_CHANNEL_HZ, SAME_CHANNEL_HZ),
        getOverlapTolerance(OVERLAP_MAXIMUM_WIDTH, OVERLAP_MAXIMUM_WIDTH));
    private final Map<Integer,SurveyEntry> mById = new HashMap<>();
    private final NavigableMap<Long,List<SurveyEntry>> mByFrequency = new TreeMap<>();
    //The persisted row order breaks distance ties and determines the first pair to merge.
    private final Map<Integer,Integer> mOrder = new HashMap<>();
    private final Comparator<SurveyEntry> mRowOrder = Comparator.comparingInt(entry -> mOrder.get(entry.getId()));
    private final Set<Integer> mChangedIds = new HashSet<>();
    private int mNextOrder;
    private long mFindRadius = MATCH_TOLERANCE_HZ;
    private final Path mFolder;
    private final SurveyResults mResults;
    private final boolean mReadOnly;
    private final List<Listener> mListeners = new CopyOnWriteArrayList<>();
    private boolean mSaveScheduled;
    private int mNextId;

    /**
     * Constructs an instance
     * @param folder of the survey, which holds the results file and recordings
     * @param results to start from
     * @param readOnly true for a reloaded survey that isn't written to
     */
    private SurveyModel(Path folder, SurveyResults results, boolean readOnly)
    {
        mFolder = folder;
        mResults = results;
        mReadOnly = readOnly;

        for(SurveyEntry entry: results.getEntries())
        {
            index(entry);
        }
    }

    /**
     * Creates the folder and results file of a new survey
     */
    public static SurveyModel create(Path folder, SurveyConfiguration configuration) throws IOException
    {
        Files.createDirectories(folder);
        SurveyResults results = new SurveyResults();
        results.setConfiguration(configuration);
        SurveyModel model = new SurveyModel(folder, results, false);
        model.save();
        return model;
    }

    /**
     * Opens the results of an earlier survey, for review
     * @param path of the results file or the survey folder
     */
    public static SurveyModel open(Path path) throws IOException
    {
        Path folder = Files.isDirectory(path) ? path : path.getParent();
        SurveyResults results = SurveyResults.load(path);

        //Surveys saved before identified signals got their protocol's channel width show it too
        for(SurveyEntry entry: results.getEntries())
        {
            SurveyFingerprint.applyChannelBandwidth(entry);
        }

        return new SurveyModel(folder, results, true);
    }

    /**
     * Survey folder
     */
    public Path getFolder()
    {
        return mFolder;
    }

    /**
     * Results file
     */
    public Path getResultsFile()
    {
        return mFolder.resolve(SurveyResults.FILE_NAME);
    }

    /**
     * Indicates if this is a reloaded survey, which isn't saved except for the user's own changes: see reviseEntry()
     */
    public boolean isReadOnly()
    {
        return mReadOnly;
    }

    /**
     * Copy of the current results
     */
    public synchronized SurveyResults getResults()
    {
        return new SurveyResults(mResults);
    }

    /**
     * Identifier of the entry nearest the frequency, within the larger of the match tolerance and half its bandwidth,
     * or null
     */
    public synchronized Integer findEntry(long frequency)
    {
        SurveyEntry best = null;
        long bestDistance = Long.MAX_VALUE;

        for(SurveyEntry entry: nearby(frequency, mFindRadius))
        {
            long distance = Math.abs(entry.getFrequency() - frequency);

            if(distance <= Math.max(MATCH_TOLERANCE_HZ, Math.round(entry.getBandwidth() / 2.0)) &&
               distance < bestDistance)
            {
                best = entry;
                bestDistance = distance;
            }
        }

        return best != null ? best.getId() : null;
    }

    /**
     * Copies of the entries whose frequency is in the range
     */
    public synchronized List<SurveyEntry> getEntries(long low, long high)
    {
        List<SurveyEntry> entries = new ArrayList<>();

        for(SurveyEntry entry: range(low, high))
        {
            entries.add(new SurveyEntry(entry));
        }

        return entries;
    }

    /**
     * Copy of the entry, or null
     */
    public synchronized SurveyEntry getEntry(int id)
    {
        SurveyEntry entry = find(id);
        return entry != null ? new SurveyEntry(entry) : null;
    }

    public void addListener(Listener listener)
    {
        mListeners.add(listener);
    }

    public void removeListener(Listener listener)
    {
        mListeners.remove(listener);
    }

    /**
     * Sets the state of the survey
     */
    public void setState(SurveyResults.State state, String message)
    {
        SurveyResults copy;

        synchronized(this)
        {
            mResults.setState(state);
            mResults.setStateMessage(message);
            copy = header();
        }

        changed();
        notifySurvey(copy);
    }

    /**
     * Changes the survey's details, e.g. the start time
     */
    public void updateSurvey(Consumer<SurveyResults> change)
    {
        SurveyResults copy;

        synchronized(this)
        {
            change.accept(mResults);
            copy = header();
        }

        changed();
        notifySurvey(copy);
    }

    /**
     * Adds the signals that a dwell found.  A signal near an existing entry's frequency updates that entry, otherwise
     * it adds an entry.  Every entry in the window, seen or not, has the dwell added to its observed time, so the duty
     * cycle covers all the time that the survey listened on the entry's frequency.
     *
     * @param signals found in the dwell
     * @param windowLow lowest frequency the dwell covered, in Hertz
     * @param windowHigh highest frequency the dwell covered, in Hertz
     * @param dwellMillis length of the dwell
     * @param time of the dwell's end, in milliseconds since the epoch
     * @return identifiers of the entries of the signals, in the order of the signals
     */
    public List<Integer> addDetections(List<BandActivityDetector.DetectedSignal> signals, long windowLow,
                                       long windowHigh, long dwellMillis, long time)
    {
        List<Integer> ids = new ArrayList<>();
        List<SurveyEntry> changed = new ArrayList<>();

        synchronized(this)
        {
            Set<SurveyEntry> seen = new HashSet<>();

            for(BandActivityDetector.DetectedSignal signal: signals)
            {
                SurveyEntry entry = match(signal);

                if(entry == null)
                {
                    entry = new SurveyEntry();
                    entry.setId(mNextId++);
                    entry.setFrequency(signal.frequency());
                    entry.setBandwidth(signal.bandwidth());
                    entry.setFirstSeen(time);
                    insert(entry);
                }

                if(seen.add(entry))
                {
                    entry.setObservations(entry.getObservations() + 1);
                    entry.setActiveMillis(entry.getActiveMillis() + Math.round(signal.dutyCycle() * dwellMillis));
                }

                entry.setLastSeen(time);

                if(Double.isNaN(entry.getPeakSnrDb()) || signal.peakSnrDb() > entry.getPeakSnrDb())
                {
                    entry.setPeakSnrDb(signal.peakSnrDb());
                }

                //The detector's width until an analysis measures it
                if(entry.getAnalyses() == 0)
                {
                    entry.setBandwidth(Math.max(entry.getBandwidth(), signal.bandwidth()));
                    markChanged(entry);
                }

                ids.add(entry.getId());
            }

            for(SurveyEntry entry: range(windowLow, windowHigh))
            {
                entry.setObservedMillis(entry.getObservedMillis() + dwellMillis);
                changed.add(new SurveyEntry(entry));
            }
        }

        changed();

        for(SurveyEntry entry: changed)
        {
            notifyEntry(entry);
        }

        return ids;
    }

    /**
     * Notes a signal on the air now, adding an entry when it's new, without changing the activity totals that
     * addDetections() keeps
     * @param signal on the air
     * @param time now, in milliseconds since the epoch
     * @return the signal's entry, and if it's new
     */
    public Tracked track(BandActivityDetector.DetectedSignal signal, long time)
    {
        return track(signal, time, 0);
    }

    /**
     * Notes a signal on the air now, as track(signal, time) does
     * @param signal on the air
     * @param time now, in milliseconds since the epoch
     * @param searchBandwidth for a new entry's analyses, or 0 for the whole analysis channel
     * @return the signal's entry, and if it's new
     */
    public Tracked track(BandActivityDetector.DetectedSignal signal, long time, double searchBandwidth)
    {
        SurveyEntry copy;
        boolean created = false;

        synchronized(this)
        {
            SurveyEntry entry = match(signal);

            if(entry == null)
            {
                created = true;
                entry = new SurveyEntry();
                entry.setId(mNextId++);
                entry.setFrequency(signal.frequency());
                entry.setBandwidth(signal.bandwidth());
                entry.setSearchBandwidth(searchBandwidth);
                entry.setFirstSeen(time);
                insert(entry);
            }

            entry.setLastSeen(time);

            if(Double.isNaN(entry.getPeakSnrDb()) || signal.peakSnrDb() > entry.getPeakSnrDb())
            {
                entry.setPeakSnrDb(signal.peakSnrDb());
            }

            if(entry.getAnalyses() == 0)
            {
                entry.setBandwidth(Math.max(entry.getBandwidth(), signal.bandwidth()));
                markChanged(entry);
            }

            copy = new SurveyEntry(entry);
        }

        changed();
        notifyEntry(copy);
        return new Tracked(copy.getId(), created);
    }

    /**
     * An entry noted by track()
     * @param id of the entry
     * @param created if the entry is new
     */
    public record Tracked(int id, boolean created)
    {
    }

    /**
     * Changes an entry
     * @param id of the entry
     * @param change to make
     * @return false when there's no such entry, e.g. it was merged into another
     */
    public boolean updateEntry(int id, Consumer<SurveyEntry> change)
    {
        SurveyEntry copy;

        synchronized(this)
        {
            SurveyEntry entry = find(id);

            if(entry == null)
            {
                return false;
            }

            changeEntry(entry, change);
            copy = new SurveyEntry(entry);
        }

        changed();
        notifyEntry(copy);
        return true;
    }

    /**
     * Largest distance between two signals' centers at which they overlap enough to be one signal
     */
    static long getOverlapTolerance(double bandwidthA, double bandwidthB)
    {
        double a = Double.isNaN(bandwidthA) ? 0 : Math.min(bandwidthA, OVERLAP_MAXIMUM_WIDTH);
        double b = Double.isNaN(bandwidthB) ? 0 : Math.min(bandwidthB, OVERLAP_MAXIMUM_WIDTH);
        return Math.max(MATCH_TOLERANCE_HZ, Math.round(OVERLAP_SHARE * (a + b)));
    }

    /**
     * Furthest from the entry's frequency to look for its signal: halfway to the nearest neighboring signal that would
     * share its analysis channel, or 0 when there's none
     */
    public synchronized double getSearchLimit(SurveyEntry entry)
    {
        long nearest = Long.MAX_VALUE;

        for(SurveyEntry other: mResults.getEntries())
        {
            long distance = Math.abs(other.getFrequency() - entry.getFrequency());

            if(other.getId() != entry.getId() && distance >= NEIGHBOR_MINIMUM_HZ && distance <= NEIGHBOR_MAXIMUM_HZ)
            {
                nearest = Math.min(nearest, distance);
            }
        }

        return nearest == Long.MAX_VALUE ? 0.0 : nearest / 2.0;
    }

    /**
     * Indicates if the analysis measured a neighboring signal rather than the entry's: so far from the entry that a
     * detection at the entry's frequency wouldn't match it.  Moving the entry there would make the next detection of
     * its own signal a new entry, which would be analyzed, moved and merged again without end.
     */
    static boolean isNeighbor(SurveyEntry entry, AnalysisSnapshot snapshot)
    {
        return snapshot.channelFrequency() > 0 && Math.abs(snapshot.channelFrequency() - entry.getFrequency()) >
            getOverlapTolerance(entry.getBandwidth(), snapshot.occupiedBandwidth());
    }

    /**
     * Indicates if two entries are the same signal, so they belong in one row: about the same frequency (for the
     * trunking protocols with data on FM audio, within one channel with the same system details), without
     * conflicting details (e.g. a different NAC is another system on the channel), and either the same protocol, or
     * one is a sighting not analyzed yet, or they're on the same channel frequency and one isn't identified.  An
     * entry being analyzed is left alone.
     */
    static boolean isSameSignal(SurveyEntry a, SurveyEntry b)
    {
        if(a.getId() == b.getId() || a.getStatus() == SurveyEntry.Status.ANALYZING ||
           b.getStatus() == SurveyEntry.Status.ANALYZING)
        {
            return false;
        }

        long distance = Math.abs(a.getFrequency() - b.getFrequency());
        boolean sameChannel = distance <= SAME_CHANNEL_HZ;
        boolean sameFmDataChannel = distance < FM_DATA_CHANNEL_HZ && a.getProtocol() != null &&
            FM_DATA_PROTOCOLS.contains(a.getProtocol()) &&
            a.getProtocol().equals(b.getProtocol()) && !a.getDetails().isEmpty() &&
            a.getDetails().equals(b.getDetails());

        long tolerance = getOverlapTolerance(SurveyFingerprint.getOccupiedBandwidth(a),
            SurveyFingerprint.getOccupiedBandwidth(b));

        if(!sameChannel && !sameFmDataChannel && distance > tolerance)
        {
            return false;
        }

        //A signal found beside identified signals is in the gap between them
        if(isOutsideSearch(a, distance) || isOutsideSearch(b, distance))
        {
            return false;
        }

        for(Map.Entry<String,String> detail: a.getDetails().entrySet())
        {
            String other = b.getDetails().get(detail.getKey());

            if(other != null && !other.equals(detail.getValue()))
            {
                return false;
            }
        }

        if(isUnanalyzed(a) || isUnanalyzed(b))
        {
            return true;
        }

        if(a.getProtocol() != null && (a.getProtocol().equals(b.getProtocol()) ||
            EDACSFlavor.isMoreSpecific(a.getProtocol(), b.getProtocol()) ||
            EDACSFlavor.isMoreSpecific(b.getProtocol(), a.getProtocol())))
        {
            return true;
        }

        return sameChannel && (!isIdentified(a) || !isIdentified(b));
    }

    /**
     * Peak SNR of an entry, or negative infinity when not measured
     */
    private static double snr(SurveyEntry entry)
    {
        return Double.isNaN(entry.getPeakSnrDb()) ? Double.NEGATIVE_INFINITY : entry.getPeakSnrDb();
    }

    /**
     * Indicates if a signal at the distance from the entry is outside the entry's search width
     */
    private static boolean isOutsideSearch(SurveyEntry entry, long distance)
    {
        return entry.getSearchBandwidth() > 0 && distance > entry.getSearchBandwidth() / 2.0;
    }

    private static boolean isUnanalyzed(SurveyEntry entry)
    {
        return entry.getStatus() == SurveyEntry.Status.DETECTED && entry.getAnalyses() == 0;
    }

    private static boolean isIdentified(SurveyEntry entry)
    {
        return entry.getStatus() == SurveyEntry.Status.IDENTIFIED || entry.getStatus() == SurveyEntry.Status.POSSIBLE;
    }

    /**
     * Rank of an entry's result: the entry with the better result keeps the merged row
     */
    private static int rank(SurveyEntry entry)
    {
        return switch(entry.getStatus())
        {
            case IDENTIFIED -> 4;
            case POSSIBLE -> 3;
            case UNIDENTIFIED -> 2;
            default -> 1;
        };
    }

    /**
     * Merges the other entry into the kept entry: the kept entry's result, both entries' activity and recordings, and
     * the details only the other entry has
     */
    static void merge(SurveyEntry kept, SurveyEntry other)
    {
        kept.setFirstSeen(Math.min(kept.getFirstSeen(), other.getFirstSeen()));
        kept.setLastSeen(Math.max(kept.getLastSeen(), other.getLastSeen()));
        kept.setObservations(kept.getObservations() + other.getObservations());
        //Both entries were observed through the same dwells
        kept.setObservedMillis(Math.max(kept.getObservedMillis(), other.getObservedMillis()));
        kept.setActiveMillis(Math.min(kept.getObservedMillis(), kept.getActiveMillis() + other.getActiveMillis()));

        if(Double.isNaN(kept.getPeakSnrDb()) || other.getPeakSnrDb() > kept.getPeakSnrDb())
        {
            kept.setPeakSnrDb(other.getPeakSnrDb());
        }

        if(kept.getAnalyses() == 0)
        {
            kept.setBandwidth(Math.max(kept.getBandwidth(), other.getBandwidth()));
        }

        kept.setAnalyses(kept.getAnalyses() + other.getAnalyses());

        if(EDACSFlavor.isMoreSpecific(other.getProtocol(), kept.getProtocol()))
        {
            kept.setProtocol(other.getProtocol());
        }

        if(kept.getProtocol() == null || kept.getProtocol().equals(other.getProtocol()))
        {
            for(Map.Entry<String,String> detail: other.getDetails().entrySet())
            {
                kept.getDetails().putIfAbsent(detail.getKey(), detail.getValue());
            }
        }

        if(kept.getChannelType() == null)
        {
            kept.setChannelType(other.getChannelType());
        }

        if(kept.getVendors() == null)
        {
            kept.setVendors(other.getVendors());
        }

        if(kept.getSignaling().isEmpty())
        {
            kept.getSignaling().addAll(other.getSignaling());
        }

        if(kept.getHeuristics().isEmpty())
        {
            kept.getHeuristics().addAll(other.getHeuristics());
        }

        kept.getRecordings().addAll(other.getRecordings());
        kept.getRecordings().sort(java.util.Comparator.comparingLong(SurveyRecording::start));
        kept.setOpcodes(io.github.dsheirer.module.analyze.OpcodeCount.merge(kept.getOpcodes(), other.getOpcodes()));
        kept.setOpcodeInventory(kept.isOpcodeInventory() || other.isOpcodeInventory());
        SurveyEvidence.merge(kept, other);
    }

    /**
     * Merges the entries in the range that are the same signal into one row each
     * @param low frequency of the range, in Hertz
     * @param high frequency of the range, in Hertz
     */
    public void consolidate(long low, long high)
    {
        List<SurveyEntry> changed = new ArrayList<>();
        List<Integer> removed = new ArrayList<>();

        synchronized(this)
        {
            TreeSet<SurveyEntry> pending = new TreeSet<>(mRowOrder);
            boolean global = low == Long.MIN_VALUE && high == Long.MAX_VALUE;

            if(global && mChangedIds.size() < mById.size() / 2)
            {
                //Every previously unmergeable pair still has the same result unless one member changed.
                for(int id: mChangedIds)
                {
                    pending.addAll(nearby(find(id).getFrequency(), SEARCH_RADIUS));
                }
            }
            else
            {
                pending.addAll(range(low, high));
            }

            while(!pending.isEmpty())
            {
                SurveyEntry a = pending.pollFirst();

                for(SurveyEntry b: nearby(a.getFrequency(), SEARCH_RADIUS))
                {
                    if(!isSameSignal(a, b))
                    {
                        continue;
                    }

                    boolean keepA = rank(a) != rank(b) ? rank(a) > rank(b) :
                        a.getConfidence() != b.getConfidence() ? a.getConfidence() > b.getConfidence() :
                        a.getObservations() != b.getObservations() ? a.getObservations() > b.getObservations() :
                        //The channel's center is the strongest peak
                        snr(a) != snr(b) ? snr(a) > snr(b) :
                        a.getId() < b.getId();
                    SurveyEntry kept = keepA ? a : b;
                    SurveyEntry other = keepA ? b : a;
                    merge(kept, other);
                    markChanged(kept);
                    pending.remove(other);
                    mResults.getEntries().remove(other);
                    removeFrequency(other.getFrequency(), other);
                    mById.remove(other.getId());
                    mOrder.remove(other.getId());
                    mChangedIds.remove(other.getId());
                    removed.add(other.getId());
                    changed.removeIf(entry -> entry.getId() == other.getId() || entry.getId() == kept.getId());
                    changed.add(new SurveyEntry(kept));

                    //Only the survivor can create new matches. Revisit its neighbors in original order,
                    //including those on the other side of a window boundary.
                    for(SurveyEntry neighbor: nearby(kept.getFrequency(), SEARCH_RADIUS))
                    {
                        if(neighbor.getFrequency() >= low && neighbor.getFrequency() <= high)
                        {
                            pending.add(neighbor);
                        }
                    }

                    break;
                }
            }
            if(global)
            {
                mChangedIds.clear();
            }
        }

        if(removed.isEmpty())
        {
            return;
        }

        changed();

        for(Integer id: removed)
        {
            for(Listener listener: mListeners)
            {
                listener.entryRemoved(id);
            }
        }

        for(SurveyEntry entry: changed)
        {
            notifyEntry(entry);
        }
    }

    /**
     * Changes an entry at the user's request, e.g. a re-evaluation, and saves the results: also the results of a
     * reloaded survey, which aren't otherwise written
     * @param id of the entry
     * @param change to make
     * @return false when there's no such entry, e.g. it was merged into another
     */
    public boolean reviseEntry(int id, Consumer<SurveyEntry> change)
    {
        if(!updateEntry(id, change))
        {
            return false;
        }

        if(mReadOnly)
        {
            write();
        }

        return true;
    }

    /**
     * Adds a signal at the user's request, e.g. one the survey missed that the user analyzed, or changes the signal's
     * entry when the survey has one at the frequency, and saves the results: also the results of a reloaded survey
     * @param frequency of the signal
     * @param bandwidth of the signal, for a new entry
     * @param time the signal was on the air, in the survey's time: milliseconds since the epoch, or for a recording,
     * the recording's start plus the position in it
     * @param change to make to the entry, new or existing
     * @return the signal's entry, and if it's new
     */
    public Tracked addSignal(long frequency, double bandwidth, long time, Consumer<SurveyEntry> change)
    {
        SurveyEntry copy;
        boolean created = false;

        synchronized(this)
        {
            Integer id = findEntry(frequency);
            SurveyEntry entry = id != null ? find(id) : null;

            if(entry == null)
            {
                created = true;
                entry = new SurveyEntry();
                entry.setId(mNextId++);
                entry.setFrequency(frequency);
                entry.setBandwidth(bandwidth);
                entry.setFirstSeen(time);
                entry.setLastSeen(time);
                insert(entry);
            }
            else
            {
                if(entry.getFirstSeen() <= 0 || time < entry.getFirstSeen())
                {
                    entry.setFirstSeen(time);
                }

                entry.setLastSeen(Math.max(entry.getLastSeen(), time));
            }

            changeEntry(entry, change);
            copy = new SurveyEntry(entry);
        }

        changed();
        notifyEntry(copy);

        if(mReadOnly)
        {
            write();
        }

        return new Tracked(copy.getId(), created);
    }

    /**
     * Writes the results file now
     */
    public void save()
    {
        if(mReadOnly)
        {
            return;
        }

        write();
    }

    /**
     * Writes the results file
     */
    private void write()
    {
        SurveyResults copy;

        synchronized(this)
        {
            mSaveScheduled = false;
            copy = new SurveyResults(mResults);
        }

        try
        {
            copy.save(getResultsFile());
        }
        catch(IOException e)
        {
            mLog.error("Unable to save survey results to " + getResultsFile(), e);
        }
    }

    /**
     * Saves the results shortly, so that a burst of changes makes one write
     */
    private void changed()
    {
        if(mReadOnly)
        {
            return;
        }

        synchronized(this)
        {
            if(mSaveScheduled)
            {
                return;
            }

            mSaveScheduled = true;
        }

        ThreadPool.SCHEDULED.schedule(this::save, SAVE_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    /**
     * Entry whose frequency matches the signal: within the larger of the tolerance and half the narrower bandwidth.
     * Called while synchronized.
     */
    private SurveyEntry match(BandActivityDetector.DetectedSignal signal)
    {
        SurveyEntry best = null;
        long bestDistance = Long.MAX_VALUE;

        for(SurveyEntry entry: nearby(signal.frequency(), SEARCH_RADIUS))
        {
            long distance = Math.abs(entry.getFrequency() - signal.frequency());
            long tolerance = getOverlapTolerance(SurveyFingerprint.getOccupiedBandwidth(entry), signal.bandwidth());

            //A signal found beside identified signals isn't the wider detection that spans them
            if(entry.getSearchBandwidth() > 0 && signal.bandwidth() > 2 * entry.getSearchBandwidth())
            {
                continue;
            }

            if(distance <= tolerance && distance < bestDistance)
            {
                best = entry;
                bestDistance = distance;
            }
        }

        return best;
    }

    /**
     * Called while synchronized
     */
    private SurveyEntry find(int id)
    {
        return mById.get(id);
    }

    private void insert(SurveyEntry entry)
    {
        mResults.getEntries().add(entry);
        index(entry);
    }

    private void index(SurveyEntry entry)
    {
        mNextId = Math.max(mNextId, entry.getId() + 1);
        mOrder.put(entry.getId(), mNextOrder++);
        mById.put(entry.getId(), entry);
        mByFrequency.computeIfAbsent(entry.getFrequency(), key -> new ArrayList<>()).add(entry);
        markChanged(entry);
    }

    private void markChanged(SurveyEntry entry)
    {
        mChangedIds.add(entry.getId());
        //A conservative upper bound is sufficient, even if the widest row is later removed.
        mFindRadius = Math.max(mFindRadius, Math.round(entry.getBandwidth() / 2.0));
    }

    private void removeFrequency(long frequency, SurveyEntry entry)
    {
        List<SurveyEntry> bucket = mByFrequency.get(frequency);
        bucket.remove(entry);

        if(bucket.isEmpty())
        {
            mByFrequency.remove(frequency);
        }
    }

    private void changeEntry(SurveyEntry entry, Consumer<SurveyEntry> change)
    {
        long frequency = entry.getFrequency();

        try
        {
            change.accept(entry);
        }
        finally
        {
            if(frequency != entry.getFrequency())
            {
                removeFrequency(frequency, entry);
                mByFrequency.computeIfAbsent(entry.getFrequency(), key -> new ArrayList<>()).add(entry);
            }

            markChanged(entry);
        }
    }

    private List<SurveyEntry> nearby(long frequency, long radius)
    {
        long low = frequency < Long.MIN_VALUE + radius ? Long.MIN_VALUE : frequency - radius;
        long high = frequency > Long.MAX_VALUE - radius ? Long.MAX_VALUE : frequency + radius;
        return range(low, high);
    }

    private List<SurveyEntry> range(long low, long high)
    {
        if(low > high || mByFrequency.isEmpty())
        {
            return List.of();
        }

        if(low <= mByFrequency.firstKey() && high >= mByFrequency.lastKey())
        {
            return mResults.getEntries();
        }

        List<SurveyEntry> rows = new ArrayList<>();
        mByFrequency.subMap(low, true, high, true).values().forEach(rows::addAll);
        rows.sort(mRowOrder);
        return rows;
    }

    /**
     * Copy of the survey details without the entries.  Called while synchronized.
     */
    private SurveyResults header()
    {
        SurveyResults copy = new SurveyResults(mResults);
        copy.setEntries(null);
        return copy;
    }

    private void notifyEntry(SurveyEntry entry)
    {
        for(Listener listener: mListeners)
        {
            listener.entryChanged(entry);
        }
    }

    private void notifySurvey(SurveyResults header)
    {
        for(Listener listener: mListeners)
        {
            listener.surveyChanged(header);
        }
    }

    /**
     * Receives survey changes
     */
    public interface Listener
    {
        /**
         * An entry was added or changed
         * @param entry copy
         */
        void entryChanged(SurveyEntry entry);

        /**
         * An entry was merged into another entry, the same signal, and removed
         * @param id of the removed entry
         */
        default void entryRemoved(int id)
        {
        }

        /**
         * The survey's state or details changed
         * @param header copy of the survey details, without the entries
         */
        void surveyChanged(SurveyResults header);
    }
}
