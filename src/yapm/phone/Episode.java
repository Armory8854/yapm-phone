package yapm.phone;

class Episode {
    long id;
    String title;
    String podcast;
    String date;
    /** In seconds, 0 if YAPM doesn't know */
    int length;
    String image;
    /** On YAPM's server */
    boolean downloaded;
    String audio;
    /** What searching looks at, made when it is first needed */
    String words;
}
