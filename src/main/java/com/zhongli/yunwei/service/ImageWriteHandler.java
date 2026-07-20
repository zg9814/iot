package com.zhongli.yunwei.service;

import com.alibaba.excel.write.handler.CellWriteHandler;
import com.alibaba.excel.write.handler.context.CellWriteHandlerContext;
import org.apache.poi.ss.usermodel.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public class ImageWriteHandler implements CellWriteHandler {

    private final String fieldName;
    private int imageColumnIndex = -1;

    public ImageWriteHandler(String fieldName) {
        this.fieldName = fieldName;
    }

    @Override
    public void afterCellDispose(CellWriteHandlerContext context) {
        Cell cell = context.getCell();
        Row row = context.getRow();
        if (cell == null || row == null) return;

        int col = cell.getColumnIndex();

        // Detect "现场照片" column by checking header row
        if (imageColumnIndex < 0) {
            Row headerRow = row.getSheet().getRow(0);
            if (headerRow != null) {
                for (int i = 0; i < headerRow.getLastCellNum(); i++) {
                    Cell hCell = headerRow.getCell(i);
                    if (hCell != null && "现场照片".equals(hCell.getStringCellValue())) {
                        imageColumnIndex = i;
                        break;
                    }
                }
            }
            if (imageColumnIndex < 0) return;
        }

        if (col != imageColumnIndex) return;

        String cellValue = cell.getStringCellValue();
        if (cellValue == null || cellValue.trim().isEmpty()) return;

        cell.setCellValue("");

        Sheet sheet = row.getSheet();
        Workbook workbook = sheet.getWorkbook();

        String[] imagePaths = cellValue.split("\\|");

        Drawing<?> drawing = sheet.getDrawingPatriarch();
        if (drawing == null) {
            drawing = sheet.createDrawingPatriarch();
        }

        for (String imgPath : imagePaths) {
            String trimmedPath = imgPath.trim();
            if (trimmedPath.isEmpty()) continue;

            File imageFile = new File("/opt/yunwei-files/" + trimmedPath);
            if (!imageFile.exists()) continue;

            byte[] imageBytes;
            try {
                imageBytes = Files.readAllBytes(imageFile.toPath());
            } catch (IOException e) {
                continue;
            }

            // Detect image type from file extension
            int pictureType;
            String lower = trimmedPath.toLowerCase();
            if (lower.endsWith(".png")) {
                pictureType = Workbook.PICTURE_TYPE_PNG;
            } else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
                pictureType = Workbook.PICTURE_TYPE_JPEG;
            } else {
                pictureType = Workbook.PICTURE_TYPE_PNG;
            }

            int pictureIdx = workbook.addPicture(imageBytes, pictureType);

            CreationHelper helper = workbook.getCreationHelper();
            ClientAnchor anchor = helper.createClientAnchor();
            anchor.setCol1(col);
            anchor.setRow1(row.getRowNum());
            anchor.setCol2(col + 1);
            anchor.setRow2(row.getRowNum() + 1);
            anchor.setDx1(5);
            anchor.setDy1(5);
            // 固定显示尺寸：约150pt宽×100pt高，1pt=12700EMU
            anchor.setDx2(150 * 12700);
            anchor.setDy2(100 * 12700);
            anchor.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);

            Picture picture = drawing.createPicture(anchor, pictureIdx);
            break;
        }

        row.setHeightInPoints(100);
    }
}
