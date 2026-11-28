package com.shifa.oms.reporting;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.shifa.oms.common.ApiException;
import com.shifa.oms.reporting.domain.TabularData;
import com.shifa.oms.reporting.dto.ReportSummary;
import com.shifa.oms.settings.AppSettings;
import com.shifa.oms.settings.CompanyLogoService;
import com.shifa.oms.settings.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a {@link TabularData} to a landscape PDF using OpenPDF (Req 20.4). The
 * PDF contains a branded Shifa Herbal Remedies header, a title plus a table whose
 * header and body rows mirror the displayed report exactly (Property 24). The row
 * matrix that is written is exposed via {@link #toMatrix(TabularData)} so fidelity
 * can be asserted at the row-model level without parsing PDF bytes.
 *
 * <p>Only the styling is branded here — the exact rows/columns/values are
 * unchanged, preserving Property 24 fidelity.
 */
@Component
public class PdfReportExporter {

    private static final Logger log = LoggerFactory.getLogger(PdfReportExporter.class);

    // --- Shifa Herbal Remedies brand palette (java.awt.Color for OpenPDF) ---
    /** Primary deep herbal green {@code #1F7A4D}. */
    private static final Color BRAND_GREEN = new Color(0x1F, 0x7A, 0x4D);
    /** Dark green for text/emphasis {@code #14532D}. */
    private static final Color DARK_GREEN = new Color(0x14, 0x53, 0x2D);
    /** Gold accent {@code #C8A24A}. */
    private static final Color GOLD = new Color(0xC8, 0xA2, 0x4A);
    /** Light green zebra row tint {@code #EAF3EC}. */
    private static final Color ROW_TINT = new Color(0xEA, 0xF3, 0xEC);
    /** Header text on green: white. */
    private static final Color WHITE = new Color(0xFF, 0xFF, 0xFF);
    /** Body text {@code #243B30}. */
    private static final Color BODY_COLOR = new Color(0x24, 0x3B, 0x30);
    /** Muted footer {@code #6B7B72}. */
    private static final Color MUTED = new Color(0x6B, 0x7B, 0x72);
    /** Thin light-gray table border. */
    private static final Color BORDER_GRAY = new Color(0xD7, 0xE1, 0xDA);

    private static final Font COMPANY_FONT = new Font(Font.HELVETICA, 16, Font.BOLD, WHITE);
    private static final Font TAGLINE_FONT = new Font(Font.HELVETICA, 9, Font.ITALIC, WHITE);
    private static final Font TITLE_FONT = new Font(Font.HELVETICA, 14, Font.BOLD, DARK_GREEN);
    private static final Font HEADER_FONT = new Font(Font.HELVETICA, 9, Font.BOLD, WHITE);
    private static final Font BODY_FONT = new Font(Font.HELVETICA, 8, Font.NORMAL, BODY_COLOR);
    private static final Font FOOTER_FONT = new Font(Font.HELVETICA, 7, Font.NORMAL, MUTED);
    private static final Font SUBTITLE_FONT = new Font(Font.HELVETICA, 9, Font.NORMAL, MUTED);
    private static final Font KPI_LABEL_FONT = new Font(Font.HELVETICA, 7, Font.NORMAL, MUTED);
    private static final Font KPI_VALUE_FONT = new Font(Font.HELVETICA, 13, Font.BOLD, DARK_GREEN);
    private static final Font KPI_SECTION_FONT = new Font(Font.HELVETICA, 9, Font.BOLD, BRAND_GREEN);
    private static final Font TOTAL_FONT = new Font(Font.HELVETICA, 8, Font.BOLD, DARK_GREEN);
    /** Pale gold behind the TOTAL row. */
    private static final Color TOTAL_TINT = new Color(0xF6, 0xEB, 0xCB);

    private static final String DEFAULT_COMPANY_NAME = "Shifa Herbal Remedies";
    private static final String TAGLINE = "Pure Herbal Wellness, Naturally";
    private static final String DEFAULT_PHONE = "+91 9302590767";
    private static final String CREDIT_LINE =
            "Designed & Developed by Weblithic — https://www.weblithic.com/";
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SettingsService settingsService;
    private final CompanyLogoService companyLogoService;
    private final ReportChartRenderer chartRenderer;

    /**
     * Spring constructor: injects settings + logo services so the branded header
     * can show the configured company name, contact, and logo, plus the chart
     * renderer so the PDF carries a bar graph above the detailed table.
     */
    @Autowired
    public PdfReportExporter(SettingsService settingsService, CompanyLogoService companyLogoService,
                             ReportChartRenderer chartRenderer) {
        this.settingsService = settingsService;
        this.companyLogoService = companyLogoService;
        this.chartRenderer = chartRenderer;
    }

    /**
     * No-arg constructor for direct/test instantiation: the branded header falls
     * back to static defaults and no logo, a bar chart is still rendered (the
     * chart renderer has no dependencies), and rendering never fails on missing
     * services.
     */
    public PdfReportExporter() {
        this(null, null, new ReportChartRenderer());
    }

    /**
     * The most table rows one PDF will hold. A PDF table is built entirely in memory and is unreadable
     * long before it gets this long (about 5,000 rows is a 150-page document), so a bigger request is
     * refused with a plain message instead of risking the server's memory. Excel has no such limit
     * (it streams) and is the right format for a full export.
     */
    static final int MAX_PDF_ROWS = 5000;

    private static void requireFitsInPdf(List<ReportSection> sections) {
        if (sections == null) {
            return;
        }
        long rows = 0;
        for (ReportSection section : sections) {
            if (section != null && section.table() != null && section.table().rows() != null) {
                rows += section.table().rows().size();
            }
        }
        if (rows > MAX_PDF_ROWS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REPORT_TOO_LARGE_FOR_PDF",
                    "This report has " + String.format(java.util.Locale.ENGLISH, "%,d", rows)
                            + " rows, which is too many for a PDF (the limit is "
                            + String.format(java.util.Locale.ENGLISH, "%,d", (long) MAX_PDF_ROWS)
                            + "). Choose a shorter period, or download the Excel file instead.");
        }
    }

    /** Renders the table into PDF bytes with the given title (no subtitle/KPIs). */
    public byte[] export(String title, TabularData table) {
        return export(title, null, null, table);
    }

    /**
     * Named table section used when a PDF contains a chart plus several detail
     * tables. The section title is optional; a null/blank title renders no
     * heading, preserving the original single-table export layout.
     */
    public record ReportSection(String title, TabularData table, List<String> totals, List<String> notes) {

        public ReportSection {
            notes = notes == null ? List.of() : List.copyOf(notes);
        }

        /** A section with no total row and no notes. */
        public ReportSection(String title, TabularData table) {
            this(title, table, null, List.of());
        }
    }

    /** Renders one table using the original report export layout. */
    public byte[] export(String title, String subtitle, ReportSummary summary, TabularData table) {
        return export(title, subtitle, summary, table, null, List.of());
    }

    /**
     * Renders one report with its TOTAL row under the table and a "How this report is
     * calculated" block after it, so the file explains what it adds up and what it leaves out.
     */
    public byte[] export(String title, String subtitle, ReportSummary summary, TabularData table,
                         List<String> totals, List<String> notes) {
        return exportWithSections(title, subtitle, summary, table,
                List.of(new ReportSection(null, table, totals, notes)));
    }

    /**
     * Renders a branded PDF with KPI cards, a chart source table, and one or
     * more detail sections. The chart is derived from {@code chartTable}; the
     * section tables remain the source of truth for the exported details.
     */
    public byte[] exportWithSections(String title, String subtitle, ReportSummary summary,
                                     TabularData chartTable, List<ReportSection> sections) {
        requireFitsInPdf(sections);
        Document document = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(document, out);
            document.open();

            writeBrandHeader(document, title);
            if (subtitle != null && !subtitle.isBlank()) {
                Paragraph sub = new Paragraph(subtitle, SUBTITLE_FONT);
                sub.setSpacingAfter(8f);
                document.add(sub);
            }
            if (summary != null) {
                writeKpis(document, summary);
            }
            if (chartTable != null) {
                writeChart(document, title, chartTable);
            }

            if (sections == null || sections.isEmpty()) {
                document.add(new Paragraph("No rows for the selected criteria.", FOOTER_FONT));
            } else {
                for (ReportSection section : sections) {
                    if (section == null || section.table() == null) {
                        continue;
                    }
                    if (section.title() != null && !section.title().isBlank()) {
                        Paragraph heading = new Paragraph(section.title(), KPI_SECTION_FONT);
                        heading.setSpacingBefore(8f);
                        heading.setSpacingAfter(4f);
                        document.add(heading);
                    }
                    writeTable(document, section.table(), section.totals());
                    writeNotes(document, section.notes());
                }
            }

            writeFooter(document);
            document.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT_PDF_FAILED",
                    "Failed to render the report PDF file.");
        }
    }

    private void writeTable(Document document, TabularData table, List<String> totals)
            throws DocumentException {
        int columns = table.columnCount();
        if (columns == 0) {
            document.add(new Paragraph("No columns.", BODY_FONT));
            return;
        }
        PdfPTable pdfTable = new PdfPTable(columns);
        pdfTable.setWidthPercentage(100);
        boolean isHeader = true;
        int bodyIndex = 0;
        for (List<String> row : toMatrix(table)) {
            for (String cellValue : row) {
                pdfTable.addCell(cell(cellValue, isHeader, bodyIndex));
            }
            if (!isHeader) {
                bodyIndex++;
            }
            isHeader = false;
        }
        if (totals != null && !totals.isEmpty() && table.rowCount() > 0) {
            for (int c = 0; c < columns; c++) {
                pdfTable.addCell(totalCell(c < totals.size() ? totals.get(c) : ""));
            }
        }
        document.add(pdfTable);
        if (table.rowCount() == 0) {
            Paragraph none = new Paragraph("No rows for the selected criteria.", FOOTER_FONT);
            none.setSpacingBefore(8f);
            document.add(none);
        }
    }

    /**
     * The "How this report is calculated" block: what the report adds up and, above all, what it
     * leaves out. The standard PDF font has no rupee sign, so it is written as "Rs. ".
     */
    private void writeNotes(Document document, List<String> notes) throws DocumentException {
        if (notes == null || notes.isEmpty()) {
            return;
        }
        Paragraph heading = new Paragraph("How this report is calculated", KPI_SECTION_FONT);
        heading.setSpacingBefore(10f);
        heading.setSpacingAfter(3f);
        document.add(heading);
        for (String note : notes) {
            Paragraph line = new Paragraph("\u2022 " + note.replace("\u20B9", "Rs. "), BODY_FONT);
            line.setSpacingAfter(2f);
            document.add(line);
        }
    }

    /** One cell of the TOTAL row: bold on a gold tint so it stands apart from the data rows. */
    private static PdfPCell totalCell(String value) {
        PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, TOTAL_FONT));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell.setPadding(4f);
        cell.setBackgroundColor(TOTAL_TINT);
        cell.setBorderColor(GOLD);
        cell.setBorderWidth(0.75f);
        return cell;
    }

    /**
     * Renders the KPI summary band: a "Summary" caption, a four-card row (Total
     * Revenue / Orders / Avg Order Value / vs Previous) and a three-card row of top
     * performers (Product / State / Salesperson). Gives the reader an at-a-glance
     * summary before the detailed table.
     */
    private void writeKpis(Document document, ReportSummary s) throws DocumentException {
        Paragraph caption = new Paragraph("Summary", KPI_SECTION_FONT);
        caption.setSpacingAfter(4f);
        document.add(caption);

        PdfPTable cards = new PdfPTable(4);
        cards.setWidthPercentage(100);
        cards.setSpacingAfter(6f);
        // Same name as the card on the Reports screen, so the two can be compared at a glance.
        cards.addCell(kpiCard("Total Revenue", "Rs. " + money(s.totalSales())));
        cards.addCell(kpiCard("Orders", Long.toString(s.orderCount())));
        cards.addCell(kpiCard("Avg Order Value", "Rs. " + money(avgOrderValue(s))));
        cards.addCell(kpiCard("vs Previous Period", changeText(s)));
        document.add(cards);

        PdfPTable performers = new PdfPTable(3);
        performers.setWidthPercentage(100);
        performers.setSpacingAfter(10f);
        performers.addCell(kpiCard("Top Product", orDash(s.topProduct())));
        performers.addCell(kpiCard("Top State", orDash(s.topState())));
        performers.addCell(kpiCard("Top Salesperson", topSalesperson(s)));
        document.add(performers);
    }

    /**
     * Renders a bar-chart image of the report (if one can be derived) between the
     * KPI band and the detailed table. The chart is a visual summary of the same
     * table and is drawn full content-width; any failure to render leaves the PDF
     * unchanged (the table is the source of truth, not the chart).
     */
    private void writeChart(Document document, String title, TabularData table) throws DocumentException {
        if (chartRenderer == null) {
            return;
        }
        byte[] png;
        try {
            png = chartRenderer.renderBarChart(title, table);
        } catch (RuntimeException e) {
            log.warn("Report chart rendering failed; exporting without a chart.");
            return;
        }
        if (png == null || png.length == 0) {
            return;
        }
        try {
            Image chart = Image.getInstance(png);
            chart.setAlignment(Element.ALIGN_CENTER);
            // Fit the chart to the content width of landscape A4 (~790pt usable).
            chart.scaleToFit(780, 300);
            chart.setSpacingAfter(10f);
            document.add(chart);
        } catch (Exception e) {
            log.warn("Failed to embed the report chart image; exporting without a chart.");
        }
    }

    /** A single KPI "card" cell: small muted label above a bold green value. */
    private static PdfPCell kpiCard(String label, String value) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(8f);
        cell.setBackgroundColor(ROW_TINT);
        cell.setBorderColor(BORDER_GRAY);
        cell.setBorderWidth(0.5f);
        Paragraph l = new Paragraph(label, KPI_LABEL_FONT);
        Paragraph v = new Paragraph(value, KPI_VALUE_FONT);
        v.setSpacingBefore(2f);
        cell.addElement(l);
        cell.addElement(v);
        return cell;
    }

    private static BigDecimal avgOrderValue(ReportSummary s) {
        BigDecimal total = s.totalSales() == null ? BigDecimal.ZERO : s.totalSales();
        return s.orderCount() == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : total.divide(BigDecimal.valueOf(s.orderCount()), 2, RoundingMode.HALF_UP);
    }

    private static String changeText(ReportSummary s) {
        if (!s.salesChangeApplicable() || s.salesChangePercent() == null) {
            return "\u2014";
        }
        BigDecimal p = s.salesChangePercent();
        String sign = p.signum() > 0 ? "+" : "";
        return sign + p.toPlainString() + "%";
    }

    private static String money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).toPlainString();
    }

    private static String orDash(String value) {
        return value == null || value.isBlank() ? "\u2014" : value;
    }

    /** The top salesperson's name, falling back to the id, then a dash. */
    private static String topSalesperson(ReportSummary s) {
        if (s.topSalespersonName() != null && !s.topSalespersonName().isBlank()) {
            return s.topSalespersonName();
        }
        return s.topSalespersonId() == null ? "\u2014" : "#" + s.topSalespersonId();
    }

    /** Renders the full-width green brand band plus the report title + gold divider. */
    private void writeBrandHeader(Document document, String title) throws DocumentException {
        String companyName = DEFAULT_COMPANY_NAME;
        if (settingsService != null) {
            try {
                AppSettings settings = settingsService.getSettings();
                if (settings != null && settings.getLegalName() != null
                        && !settings.getLegalName().isBlank()) {
                    companyName = settings.getLegalName();
                }
            } catch (RuntimeException e) {
                log.warn("Failed to load settings for report header; using defaults.");
            }
        }

        PdfPTable band = new PdfPTable(new float[] {2f, 8f});
        band.setWidthPercentage(100);

        // Left: logo when present.
        PdfPCell logoCell = new PdfPCell();
        logoCell.setBorder(PdfPCell.NO_BORDER);
        logoCell.setBackgroundColor(BRAND_GREEN);
        logoCell.setPadding(8f);
        logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        Image logo = loadLogo();
        if (logo != null) {
            logo.scaleToFit(120, 48);
            logoCell.addElement(logo);
        }
        band.addCell(logoCell);

        // Right: company name + tagline.
        PdfPCell brandCell = new PdfPCell();
        brandCell.setBorder(PdfPCell.NO_BORDER);
        brandCell.setBackgroundColor(BRAND_GREEN);
        brandCell.setPadding(8f);
        brandCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        brandCell.addElement(new Paragraph(companyName, COMPANY_FONT));
        brandCell.addElement(new Paragraph(TAGLINE, TAGLINE_FONT));
        band.addCell(brandCell);

        document.add(band);

        // Thin gold divider rule under the band.
        PdfPTable divider = new PdfPTable(1);
        divider.setWidthPercentage(100);
        PdfPCell rule = new PdfPCell();
        rule.setFixedHeight(3f);
        rule.setBackgroundColor(GOLD);
        rule.setBorder(PdfPCell.NO_BORDER);
        divider.addCell(rule);
        document.add(divider);

        Paragraph heading = new Paragraph(title == null ? "Report" : title, TITLE_FONT);
        heading.setSpacingBefore(8f);
        heading.setSpacingAfter(8f);
        document.add(heading);
    }

    /** Muted footer with company contact, timestamp, and the Weblithic credit line. */
    private void writeFooter(Document document) throws DocumentException {
        String phone = DEFAULT_PHONE;
        String email = null;
        if (settingsService != null) {
            try {
                AppSettings settings = settingsService.getSettings();
                if (settings != null) {
                    if (settings.getContactPhone() != null && !settings.getContactPhone().isBlank()) {
                        phone = settings.getContactPhone();
                    }
                    if (settings.getContactEmail() != null && !settings.getContactEmail().isBlank()) {
                        email = settings.getContactEmail();
                    }
                }
            } catch (RuntimeException e) {
                log.warn("Failed to load settings for report footer; using defaults.");
            }
        }

        StringBuilder contact = new StringBuilder(phone);
        if (email != null) {
            contact.append("  |  ").append(email);
        }
        contact.append("  |  Generated: ").append(LocalDateTime.now().format(TIMESTAMP));

        // Gold divider rule above the footer.
        PdfPTable divider = new PdfPTable(1);
        divider.setWidthPercentage(100);
        divider.setSpacingBefore(10f);
        PdfPCell rule = new PdfPCell();
        rule.setFixedHeight(2f);
        rule.setBackgroundColor(GOLD);
        rule.setBorder(PdfPCell.NO_BORDER);
        divider.addCell(rule);
        document.add(divider);

        Paragraph contactLine = new Paragraph(contact.toString(), FOOTER_FONT);
        contactLine.setSpacingBefore(4f);
        document.add(contactLine);

        Paragraph credit = new Paragraph(CREDIT_LINE, FOOTER_FONT);
        document.add(credit);
    }

    /** Loads the branded logo image, or {@code null} when absent/undecodable. */
    private Image loadLogo() {
        if (companyLogoService == null) {
            return null;
        }
        try {
            byte[] bytes = companyLogoService.currentLogoPng().orElse(null);
            if (bytes == null || bytes.length == 0) {
                return null;
            }
            return Image.getInstance(bytes);
        } catch (Exception e) {
            log.warn("Failed to embed company logo into the report PDF; using text brand.");
            return null;
        }
    }

    /**
     * The full cell matrix that {@link #export} renders: row 0 is the header,
     * rows 1..n are the data rows, in column order. Used to verify the PDF
     * carries the same rows/columns as the displayed report (Property 24).
     */
    public static List<List<String>> toMatrix(TabularData table) {
        List<List<String>> matrix = new ArrayList<>();
        matrix.add(new ArrayList<>(table.headers()));
        for (List<String> row : table.rows()) {
            matrix.add(new ArrayList<>(row));
        }
        return matrix;
    }

    private static PdfPCell cell(String value, boolean header, int bodyIndex) {
        PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, header ? HEADER_FONT : BODY_FONT));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell.setPadding(header ? 5f : 3f);
        if (header) {
            cell.setBackgroundColor(BRAND_GREEN);
            cell.setBorderColor(BRAND_GREEN);
        } else {
            // Zebra striping: alternate light-green tint and white.
            cell.setBackgroundColor(bodyIndex % 2 == 0 ? WHITE : ROW_TINT);
            cell.setBorderColor(BORDER_GRAY);
            cell.setBorderWidth(0.5f);
        }
        return cell;
    }
}
