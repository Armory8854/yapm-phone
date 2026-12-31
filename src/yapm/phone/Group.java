package yapm.phone;

import java.util.List;

/** Podcasts that the user put together on YAPM's web page */
class Group extends Podcast {
    static final String PREFIX = "group:";
    long id;
    List<Podcast> podcasts;

    @Override
    String list() {
        return PREFIX + id;
    }

    boolean has(String title) {
        for (Podcast podcast : podcasts) if (podcast.title.equals(title)) return true;
        return false;
    }
}
