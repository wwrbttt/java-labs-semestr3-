package library.api;

import library.experiments.ExperimentResult;

public class ExperimentData {
    public String text;
    public String csv;
    public ExperimentData() { }
    public ExperimentData(ExperimentResult result) { text = result.text(); csv = result.csv(); }
}
