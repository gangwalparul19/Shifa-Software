package com.shifa.oms.reporting;

import com.shifa.oms.common.ApiException;
import com.shifa.oms.reporting.domain.TabularData;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Renders a {@link TabularData} to an {@code .xlsx} workbook using Apache POI
 * (Req 20.4, 23.1). The workbook is a faithful encoding of the table: a bold
 * header row followed by one sheet row per data row, cells in the same column
 * order (Property 24). No values are added or dropped, so reading the workbook
 * back yields the same table.
 */
@Component
public class ExcelReportExporter {

    /**
     * How many rows POI keeps in memory while writing; older rows are streamed to a temporary file
     * and dropped. A plain {@code XSSFWorkbook} holds EVERY cell as an object (roughly 150 bytes each),
     * so a 60,000-row report with 20 columns needed a couple of hundred MB on top of the data itself
     * on a 640 MB heap. Streaming keeps the workbook's own footprint small and constant.
     */
    private static final int ROW_WINDOW = 200;

    /** Renders one table into a workbook with a sheet named after the report. */
    public byte[] export(String sheetName, TabularData table) {
        return exportWorkbook(Map.of(sheetName, table));
    }

    /**
     * Renders several related tables into one workbook. Linked map order is
     * preserved so the summary sheet appears before the detail sheets.
     */
    public byte[] exportWorkbook(Map<String, TabularData> tables) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(ROW_WINDOW);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);

            for (Map.Entry<String, TabularData> entry : tables.entrySet()) {
                TabularData table = entry.getValue();
                SXSSFSheet sheet = workbook.createSheet(safeSheetName(entry.getKey()));
                Row header = sheet.createRow(0);
                List<String> headers = table.headers();
                for (int c = 0; c < headers.size(); c++) {
                    Cell cell = header.createCell(c);
                    cell.setCellValue(headers.get(c));
                    cell.setCellStyle(headerStyle);
                }

                int r = 1;
                for (List<String> dataRow : table.rows()) {
                    Row row = sheet.createRow(r++);
                    for (int c = 0; c < dataRow.size(); c++) {
                        row.createCell(c).setCellValue(dataRow.get(c));
                    }
                }
                fitColumns(sheet, table, null);
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT_EXCEL_FAILED",
                    "Failed to render the report Excel file.");
        }
    }

    /**
     * Headers whose values are identifiers, not quantities: they stay text even when every
     * value happens to be digits (a mobile number, a tracking number), so nothing is turned
     * into a number that Excel would then show in scientific notation or strip of zeros.
     */
    private static final java.util.Set<String> TEXT_ONLY_HEADERS = java.util.Set.of(
            "mobile", "awb", "order", "po number", "phone");

    private static final java.util.regex.Pattern PLAIN_NUMBER =
            java.util.regex.Pattern.compile("[+-]?\\d+(\\.\\d+)?");

    /**
     * Renders a report the way it should be read and checked:
     * <ul>
     *   <li>the header stays in row 1 and the data starts straight under it, so the sheet is
     *       still a clean table for filters and pivot tables;</li>
     *   <li>numeric columns are written as real numbers, so Excel can add them up (the status
     *       bar shows a Sum) and sort them correctly, instead of as text;</li>
     *   <li>the TOTAL row follows the data, added up from the very same rows;</li>
     *   <li>below it, a "How this report is calculated" block lists the notes, including what
     *       is left out.</li>
     * </ul>
     */
    public byte[] exportReport(String sheetName, TabularData table, List<String> totals, List<String> notes) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(ROW_WINDOW);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);

            SXSSFSheet sheet = workbook.createSheet(safeSheetName(sheetName));
            List<String> headers = table.headers();
            Row header = sheet.createRow(0);
            for (int c = 0; c < headers.size(); c++) {
                Cell cell = header.createCell(c);
                cell.setCellValue(headers.get(c));
                cell.setCellStyle(headerStyle);
            }

            boolean[] numeric = numericColumns(table);
            Map<String, CellStyle> numberStyles = new java.util.HashMap<>();
            int r = 1;
            for (List<String> dataRow : table.rows()) {
                Row row = sheet.createRow(r++);
                for (int c = 0; c < dataRow.size(); c++) {
                    writeCell(workbook, row, c, dataRow.get(c), numeric[c], false, bold, numberStyles);
                }
            }

            if (totals != null && !totals.isEmpty()) {
                Row row = sheet.createRow(r++);
                for (int c = 0; c < totals.size(); c++) {
                    writeCell(workbook, row, c, totals.get(c), c < numeric.length && numeric[c], true, bold,
                            numberStyles);
                }
            }

            // Size the columns from the table itself (never from the long notes written below it).
            fitColumns(sheet, table, totals);
            sheet.createFreezePane(0, 1);

            if (notes != null && !notes.isEmpty()) {
                r++; // one blank row between the table and the notes
                Cell title = sheet.createRow(r++).createCell(0);
                title.setCellValue("How this report is calculated");
                title.setCellStyle(headerStyle);
                for (String note : notes) {
                    sheet.createRow(r++).createCell(0).setCellValue(note);
                }
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT_EXCEL_FAILED",
                    "Failed to render the report Excel file.");
        }
    }

    private static void writeCell(Workbook workbook, Row row, int column, String value, boolean numeric,
                                  boolean emphasised, Font bold, Map<String, CellStyle> cache) {
        Cell cell = row.createCell(column);
        String text = value == null ? "" : value;
        if (numeric && !text.isBlank() && isPlainNumber(text.trim())) {
            java.math.BigDecimal number = new java.math.BigDecimal(text.trim());
            cell.setCellValue(number.doubleValue());
            cell.setCellStyle(numberStyle(workbook, number.scale(), emphasised, bold, cache));
            return;
        }
        cell.setCellValue(text);
        if (emphasised) {
            cell.setCellStyle(numberStyle(workbook, -1, true, bold, cache));
        }
    }

    /** One cached style per (decimal places, emphasised) pair; scale -1 means plain text. */
    private static CellStyle numberStyle(Workbook workbook, int scale, boolean emphasised, Font bold,
                                         Map<String, CellStyle> cache) {
        return cache.computeIfAbsent(scale + ":" + emphasised, key -> {
            CellStyle style = workbook.createCellStyle();
            if (scale >= 0) {
                String format = scale == 0 ? "#,##0" : "#,##0." + "0".repeat(scale);
                style.setDataFormat(workbook.createDataFormat().getFormat(format));
            }
            if (emphasised) {
                style.setFont(bold);
                style.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            }
            return style;
        });
    }

    /**
     * A column is written as numbers only when it is clearly a quantity: it is not an
     * identifier column, has at least one value, and EVERY non-blank value is a plain number
     * (no leading zeros, at most 15 digits, which Excel can hold exactly).
     */
    private static boolean[] numericColumns(TabularData table) {
        List<String> headers = table.headers();
        boolean[] numeric = new boolean[headers.size()];
        for (int c = 0; c < headers.size(); c++) {
            if (TEXT_ONLY_HEADERS.contains(headers.get(c).trim().toLowerCase(java.util.Locale.ROOT))) {
                continue;
            }
            boolean any = false;
            boolean allNumbers = true;
            for (List<String> row : table.rows()) {
                String cell = c < row.size() ? row.get(c) : null;
                if (cell == null || cell.isBlank()) {
                    continue;
                }
                if (!isPlainNumber(cell.trim())) {
                    allNumbers = false;
                    break;
                }
                any = true;
            }
            numeric[c] = any && allNumbers;
        }
        return numeric;
    }

    private static boolean isPlainNumber(String value) {
        if (!PLAIN_NUMBER.matcher(value).matches()) {
            return false;
        }
        String digits = value.replaceFirst("^[+-]", "");
        String whole = digits.contains(".") ? digits.substring(0, digits.indexOf('.')) : digits;
        boolean leadingZero = whole.length() > 1 && whole.startsWith("0");
        return !leadingZero && digits.replace(".", "").length() <= 15;
    }

    /** Narrowest and widest a column is made, in characters. */
    private static final int MIN_COLUMN_CHARS = 8;
    private static final int MAX_COLUMN_CHARS = 60;

    /**
     * Sets each column's width from the longest text in it (header, data rows and the totals row),
     * plus a little room for the thousands separators a number format adds.
     *
     * <p>This replaces POI's {@code autoSizeColumn}, which measures every cell with AWT font metrics: on
     * a 30,000-row sheet that alone took about 18 seconds, and on a server with no fonts installed it
     * also fills the log with Fontconfig warnings. Counting characters is instant and gives widths
     * that are as good for reading a table.
     */
    private static void fitColumns(Sheet sheet, TabularData table, List<String> totals) {
        List<String> headers = table.headers();
        int[] widest = new int[headers.size()];
        for (int c = 0; c < headers.size(); c++) {
            widest[c] = headers.get(c) == null ? 0 : headers.get(c).length();
        }
        for (List<String> row : table.rows()) {
            for (int c = 0; c < widest.length && c < row.size(); c++) {
                String cell = row.get(c);
                if (cell != null && cell.length() > widest[c]) {
                    widest[c] = cell.length();
                }
            }
        }
        if (totals != null) {
            for (int c = 0; c < widest.length && c < totals.size(); c++) {
                String cell = totals.get(c);
                if (cell != null && cell.length() > widest[c]) {
                    widest[c] = cell.length();
                }
            }
        }
        for (int c = 0; c < widest.length; c++) {
            int chars = Math.max(MIN_COLUMN_CHARS, Math.min(MAX_COLUMN_CHARS, widest[c] + 3));
            sheet.setColumnWidth(c, chars * 256);
        }
    }

    /** Excel sheet names are limited to 31 chars and may not contain certain symbols. */
    private static String safeSheetName(String name) {
        String base = (name == null || name.isBlank()) ? "Report" : name.replaceAll("[\\\\/*?:\\[\\]]", " ");
        return base.length() > 31 ? base.substring(0, 31) : base;
    }
}
