package library.api;

public class ImportInfo {
    public int schema_version;
    public int count;
    public String[] warnings = new String[0];
    public ImportInfo() { }
    public ImportInfo(int version, int count) { this.schema_version = version; this.count = count; }
}
