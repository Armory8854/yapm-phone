package yapm.phone;

class Podcast {
    String title;
    String image;
    boolean oldestFirst;

    /** What a list of its episodes is called, see Library.list */
    String list() {
        return title;
    }
}
