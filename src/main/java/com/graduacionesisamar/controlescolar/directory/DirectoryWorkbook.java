package com.graduacionesisamar.controlescolar.directory;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.*;
import java.util.List;

public final class DirectoryWorkbook {
    private DirectoryWorkbook() {}
    public static final int LIMIT = 20000;

    public static ResponseEntity<byte[]> response(String filename, byte[] bytes) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=" + filename)
                .header("Cache-Control", "no-store")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    public static void checkLimit(long count) {
        if (count > LIMIT) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Demasiados registros. Aplica filtros adicionales.");
    }

    public static byte[] build(String name, String[] headers, int[] widths, List<String[]> rows) {
        checkLimit(rows.size());
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet(name);
            var header = sheet.createRow(0);
            var style = book.createCellStyle();
            var font = book.createFont();
            font.setBold(true); style.setFont(font);
            for (int i=0;i<headers.length;i++) {
                var cell=header.createCell(i); cell.setCellValue(headers[i]); cell.setCellStyle(style);
                sheet.setColumnWidth(i,widths[i]*256);
            }
            int index=1;
            for (String[] values:rows) {
                var row=sheet.createRow(index++);
                for(int i=0;i<values.length;i++) row.createCell(i).setCellValue(values[i]==null?"":values[i]);
            }
            sheet.createFreezePane(0,1);
            sheet.setAutoFilter(new CellRangeAddress(0,index-1,0,headers.length-1));
            book.write(out); return out.toByteArray();
        } catch(IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"No se pudo generar el Excel.");
        }
    }
}
