package prog11;

import prog05.ArrayQueue;

import java.util.*;

/** Crawls web pages, indexes words and links, ranks pages, and retrieves matching URLs. */
public class NotGPT implements SearchEngine {

    // Map URLs and words to their simulated disk locations.
    Map<String, Long> urlToIndex = new TreeMap<>();
    Map<String, Long> wordToIndex = new HashMap<>();
    HardDisk pageDisk = new HardDisk();
    HardDisk wordDisk = new HardDisk();

    @Override
    public void collect(Browser browser, List<String> startingURLs) {
        Queue pageQueue = new ArrayQueue();
        System.out.println("starting pages " + startingURLs);

        for (String currUrl : startingURLs) {
            if (urlToIndex.containsKey(currUrl) == false) {
                pageQueue.offer(indexPage(currUrl));
            }
        }

        while (pageQueue.isEmpty() == false) {
            System.out.println("queue " + pageQueue);

            Map<String, Boolean> seenWordsMap = new HashMap<>();
            Set<String> seenURLSet = new HashSet<>();
            Long pageIndex = (Long) pageQueue.poll();
            InfoFile pageInfoFile = pageDisk.get(pageIndex);
            String pageURL = pageInfoFile.data;
            boolean loaded = browser.loadPage(pageURL);

            System.out.println("dequeued " + pageInfoFile);

            // Index outgoing links once per page and enqueue new destinations.
            if (loaded == true) {
                List<String> listOfUrl = browser.getURLs();
                System.out.println("urls " + listOfUrl);
                for (String currIndex : listOfUrl) {
                    if (seenURLSet.contains(currIndex) == false) {
                        long urlIndex;
                        if (urlToIndex.containsKey(currIndex)) {
                            urlIndex = urlToIndex.get(currIndex);
                        } else {
                            urlIndex = indexPage(currIndex);
                            pageQueue.offer(urlIndex);
                        }

                        pageInfoFile.indices.add(urlIndex);
                        seenURLSet.add(currIndex);
                    }
                }
                pageDisk.put(pageIndex, pageInfoFile);
                System.out.println("updated page file " + pageInfoFile);

                // Build the inverted index: each distinct word points to the page containing it.
                List<String> listOfWords = browser.getWords();
                System.out.println("words " + listOfWords);
                for (String currIndex : listOfWords) {
                    if (seenWordsMap.containsKey(currIndex) == false) {
                        long wordIndex;
                        if (wordToIndex.containsKey(currIndex)) {
                            wordIndex = wordToIndex.get(currIndex);
                        } else {
                            wordIndex = indexWord(currIndex);
                        }

                        InfoFile wordInfoFile = wordDisk.get(wordIndex);
                        wordInfoFile.indices.add(pageIndex);
                        seenWordsMap.put(currIndex, true);
                        wordDisk.put(wordIndex, wordInfoFile);
                        System.out.println("updated word file " + wordInfoFile);
                        if (seenWordsMap.containsKey(currIndex) == false) seenWordsMap.put(currIndex, true);
                    }
                }
            }
        }

    }

    @Override
    public void rank(boolean fast) {

        for (Map.Entry<Long,InfoFile> entry : pageDisk.entrySet()) {
            long pageIndex = entry.getKey();
            InfoFile infoFile = entry.getValue();
            infoFile.influence = 1.0;
            infoFile.influenceTemp = 0.0;
        }

        int count = 0;// Number of pages with no outgoing links.
        for (Map.Entry<Long,InfoFile> entry : pageDisk.entrySet()) {
            long pageIndex = entry.getKey();
            InfoFile infoFile = entry.getValue();
            if (infoFile.indices.isEmpty()) count++;
        }

        double defaultInfluence = 1.0 * count / pageDisk.size();

        if (fast == false) {
            for (int i = 0; i < 20; i++)
                rankSlow(defaultInfluence);
        } else if (fast == true) {
            for (int i = 0; i < 20; i++)
                rankFast(defaultInfluence);
        }

    }

    // Compare page indices by their calculated influence.
    public class PageComparator implements Comparator<Long> {

        @Override
        public int compare(Long pageIndex1, Long pageIndex2) {
            return Double.compare(pageDisk.get(pageIndex1).influence, pageDisk.get(pageIndex2).influence);
        }
    }

    @Override
    public String[] search(List<String> searchWords, int numResults) {

        // Remove unindexed search terms before intersecting their page lists.
        Iterator<String> searchIterator = searchWords.iterator();
        while (searchIterator.hasNext()) {
            if (!wordToIndex.containsKey(searchIterator.next())) {
                searchIterator.remove();
            }
        }
        if (searchWords.isEmpty()) return new String[0];

        // Track a cursor in each word's list of matching page indices.
        PriorityQueue<Long> bestPageIndices = new PriorityQueue<>(new PageComparator());
        Iterator<Long>[] wordPageIndexIterators = (Iterator<Long>[]) new Iterator[searchWords.size()];
        long[] currentPageIndex;
        int count = 0;

        for (String currWord : searchWords) {
            InfoFile infoFile = wordDisk.get(wordToIndex.get(currWord));
            List<Long> indices = infoFile.indices;
            wordPageIndexIterators[count] = indices.iterator();
            count++;
        }

        currentPageIndex = new long[searchWords.size()];

        // A page matches when all word-list cursors reach the same page index.
        while (getNextPageIndices(currentPageIndex, wordPageIndexIterators)) {
            if (allEqual(currentPageIndex)) {
                InfoFile infoFile = pageDisk.get(currentPageIndex[0]);
                System.out.println(infoFile.data);

                // Keep only the highest-ranked matching pages in a bounded priority queue.
                if (bestPageIndices.size() < numResults) {
                    bestPageIndices.offer(currentPageIndex[0]);
                } else if (bestPageIndices.size() == numResults) {
                    double temp = pageDisk.get(bestPageIndices.peek()).influence;
                    if (infoFile.influence > temp) {
                        bestPageIndices.poll();
                        bestPageIndices.offer(currentPageIndex[0]);
                    }
                }
            }
        }

        // Extract the lowest-ranked match first, filling the output in reverse order.
        String[] resultsQueue = new String[bestPageIndices.size()];

        for (int fromBack = resultsQueue.length - 1; !bestPageIndices.isEmpty(); fromBack--) {
            String currWord = pageDisk.get(bestPageIndices.poll()).data;
            resultsQueue[fromBack] = currWord;
        }

        return resultsQueue;
    }

    /** Check if all elements in an array of long are equal.
     @param array an array of numbers
     @return true if all are equal, false otherwise
     */
    private boolean allEqual(long[] array) {

        if (array.length <= 1) return true;

        long currEle = array[0];
        for (int i = 1; i < array.length; i++) {
            if (array[i] != currEle) return false;
        }
        return true;
    }

    /** Get the largest element of an array of long.
     @param array an array of numbers
     @return largest element
     */
    private long getLargest (long[] array) {
        long largest = array[0];
        for (int i = 1; i < array.length; i++) {
            if (array[i] > largest) largest = array[i];
        }
        return largest;
    }

    /** If all the elements of currentPageIndex are equal,
     set each one to the next() of its Iterator,
     but if any Iterator hasNext() is false, just return false.

     Otherwise, do that for every element not equal to the largest element.

     Return true.

     @param currentPageIndex array of current page indices
     @param wordPageIndexIterators array of iterators with next page indices
     @return true if all page indices are updated, false otherwise
     */
    private boolean getNextPageIndices (long[] currentPageIndex, Iterator<Long>[] wordPageIndexIterators) {

        if (allEqual(currentPageIndex)) {
            for (int i = 0; i < currentPageIndex.length; i++) {
                if (wordPageIndexIterators[i].hasNext()) {
                    currentPageIndex[i] = wordPageIndexIterators[i].next();
                } else return false;
            }
        } else {
            long largestEle = getLargest(currentPageIndex);
            for (int i = 0; i < currentPageIndex.length; i++) {
                if (currentPageIndex[i] != largestEle) {
                    if (!wordPageIndexIterators[i].hasNext()) {
                        return false;
                    } else {
                        currentPageIndex[i] = wordPageIndexIterators[i].next();
                    }
                }
            }
        }
        return true;
    }

    /** Allocates a disk record and index entry for a new page. */
    public long indexPage(String url) {

        long index = pageDisk.newFile();
        InfoFile infoFile = new InfoFile(url);

        pageDisk.put(index,infoFile);
        urlToIndex.put(url,index);

        System.out.println("indexing page " + index + " " + infoFile);

        return index;

    }

    /** Allocates a disk record and index entry for a new word. */
    public long indexWord(String word) {
        long index = wordDisk.newFile();
        InfoFile infoFile = new InfoFile(word);

        wordDisk.put(index,infoFile);
        wordToIndex.put(word,index);

        System.out.println("indexing word " + index + " " + infoFile);

        return index;
    }

    /** Distributes influence across outgoing links and then applies the accumulated totals. */
    void rankSlow (double defaultInfluence) {

        for (Map.Entry<Long,InfoFile> entry : pageDisk.entrySet()) {
            long pageIndex = entry.getKey();
            InfoFile infoFile = entry.getValue();
            double influencePerIndex = infoFile.influence/infoFile.indices.size();

            for (long index : infoFile.indices) {
                InfoFile pageFile = pageDisk.get(index);
                pageFile.influenceTemp = pageFile.influenceTemp + influencePerIndex;
            }
        }
        for (Map.Entry<Long,InfoFile> entry : pageDisk.entrySet()) {
            long pageIndex = entry.getKey();
            InfoFile infoFile = entry.getValue();

            infoFile.influence = infoFile.influenceTemp + defaultInfluence;
            infoFile.influenceTemp = 0.0;
        }

    }

    // The fast ranking pass aggregates sorted votes by destination page.
    void rankFast (double defaultInfluence) {
        int count = 0;
        List<Vote> votesList = new ArrayList<>();

        for (Map.Entry<Long, InfoFile> entry : pageDisk.entrySet()) {
            long pageIndex = entry.getKey();
            InfoFile infoFile = entry.getValue();
            for (long index : infoFile.indices) {
                double voteValue = infoFile.influence / infoFile.indices.size();
                votesList.add(new Vote(index, voteValue));
            }
        }

        Collections.sort(votesList);
        Iterator<Vote> voteIterator = votesList.iterator();
        Vote vote = null;
        if (voteIterator.hasNext()) {
            vote = voteIterator.next();
        }

        for (Map.Entry<Long, InfoFile> entry : pageDisk.entrySet()) {
            long pageIndex = entry.getKey();
            InfoFile infoFile = entry.getValue();

            while (vote != null) {
                boolean endLoop = false;

                if (pageIndex < vote.index) {
                    endLoop = true;
                } else if (pageIndex == vote.index) {
                    infoFile.influenceTemp = infoFile.influenceTemp + vote.vote;
                    if (++count < votesList.size()) {
                        vote = voteIterator.next();
                    } else {
                        endLoop = true;
                    }
                }
                if (endLoop == true) {
                    infoFile.influence = infoFile.influenceTemp + defaultInfluence;
                    infoFile.influenceTemp = 0.0;
                    break;
                }
            }
        }
    }

    public class Vote implements Comparable<Vote> {
        double vote;
        Long index;

        public Vote(Long index, double vote) {
            this.index = index;
            this.vote = vote;
        }

        @Override
        public int compareTo(Vote temp) {
            int indexComp = Long.compare(this.index, temp.index);

            if (indexComp != 0) return indexComp;
            else return Double.compare(this.vote, temp.vote);

        }
    }

}
