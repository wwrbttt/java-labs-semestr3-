package library.experiments;

public class ExperimentResult {
    private String text;
    private String csv;
    public ExperimentResult(String text, String csv) { this.text = text; this.csv = csv; }
    public String text() { return text; }
    public String csv() { return csv; }
}
