package com.example.engine.office

enum class OfficeTemplateKind(
    val title: String,
    val subtitle: String,
    val fileExtension: String
) {
    APA7_PAPER("APA 7 Academic Paper", "Title, Abstract, Headings, Tables & References (.docx)", "docx"),
    PRO_RESUME("Professional CV / Resume", "Executive Summary, Experience Table & Skills (.docx)", "docx"),
    NEPALI_APPLICATION("नेपाली निवेदन (Official Letter)", "Formal Nepali Devanagari application template (.docx)", "docx"),
    BUSINESS_BUDGET("Monthly Business Budget", "Live SUM, SUMIF, AVERAGE & IF formulas + Chart ready (.xlsx)", "xlsx")
}

/**
 * Built-in offline Templates Studio catalog generating real formatted `.docx` and `.xlsx` files.
 */
object TemplateStudioCatalog {

    fun buildWordTemplate(kind: OfficeTemplateKind): RichDocumentModel = when (kind) {
        OfficeTemplateKind.APA7_PAPER -> RichDocumentModel(
            title = "APA 7 Research Paper",
            blocks = listOf(
                RichBlock.Paragraph(
                    text = "Title of the Academic Research Paper",
                    style = ParagraphBlockStyle.TITLE,
                    alignment = RichTextAlign.CENTER
                ),
                RichBlock.Paragraph(
                    text = "Author Name · Department · University · Date",
                    style = ParagraphBlockStyle.BODY,
                    alignment = RichTextAlign.CENTER,
                    isItalic = true
                ),
                RichBlock.Paragraph(text = "Abstract", style = ParagraphBlockStyle.HEADING_1, alignment = RichTextAlign.CENTER),
                RichBlock.Paragraph(
                    text = "Write a concise 150–250 word summary of your research objectives, methodology, key findings, and conclusions.",
                    style = ParagraphBlockStyle.BODY
                ),
                RichBlock.Paragraph(text = "1. Introduction", style = ParagraphBlockStyle.HEADING_1),
                RichBlock.Paragraph(
                    text = "Introduce the research problem, literature gap, and study significance with in-text citations (Author, 2026).",
                    style = ParagraphBlockStyle.BODY
                ),
                RichBlock.Paragraph(text = "2. Methodology & Data Summary", style = ParagraphBlockStyle.HEADING_1),
                RichBlock.Table(
                    rows = listOf(
                        listOf("Variable", "Sample (n)", "Mean", "SD"),
                        listOf("Group A", "120", "78.4", "6.2"),
                        listOf("Group B", "120", "84.1", "5.8")
                    )
                ),
                RichBlock.Paragraph(text = "References", style = ParagraphBlockStyle.HEADING_1),
                RichBlock.Paragraph(
                    text = "Author, A. A. (2026). Title of work in sentence case. Journal Name, 12(3), 45–60.",
                    style = ParagraphBlockStyle.BODY
                )
            )
        )

        OfficeTemplateKind.PRO_RESUME -> RichDocumentModel(
            title = "Professional Resume",
            blocks = listOf(
                RichBlock.Paragraph(
                    text = "YOUR FULL NAME",
                    style = ParagraphBlockStyle.TITLE,
                    textColorHex = "#1D4ED8"
                ),
                RichBlock.Paragraph(
                    text = "City, Country · email@domain.com · +977-98XXXXXXXX · linkedin.com/in/yourname",
                    style = ParagraphBlockStyle.BODY
                ),
                RichBlock.Paragraph(text = "Executive Summary", style = ParagraphBlockStyle.HEADING_2, textColorHex = "#1D4ED8"),
                RichBlock.Paragraph(
                    text = "Results-driven professional with proven expertise in product leadership, software engineering, and cross-functional delivery.",
                    style = ParagraphBlockStyle.BODY
                ),
                RichBlock.Paragraph(text = "Experience", style = ParagraphBlockStyle.HEADING_2, textColorHex = "#1D4ED8"),
                RichBlock.Table(
                    rows = listOf(
                        listOf("Role", "Organization", "Duration"),
                        listOf("Senior Product Engineer", "MindSparQ Tech", "2024 – Present"),
                        listOf("Software Developer", "Previous Company", "2021 – 2024")
                    )
                ),
                RichBlock.Paragraph(text = "Key Achievements", style = ParagraphBlockStyle.HEADING_3),
                RichBlock.Paragraph(text = "Led end-to-end delivery of offline-first Android productivity platform.", style = ParagraphBlockStyle.BULLET),
                RichBlock.Paragraph(text = "Improved document rendering performance and security compliance.", style = ParagraphBlockStyle.BULLET)
            )
        )

        OfficeTemplateKind.NEPALI_APPLICATION -> RichDocumentModel(
            title = "नेपाली निवेदन",
            blocks = listOf(
                RichBlock.Paragraph(text = "मिति: २०८३/०९/०५", style = ParagraphBlockStyle.BODY, alignment = RichTextAlign.RIGHT),
                RichBlock.Paragraph(text = "श्रीमान् प्रमुख ज्यू,", style = ParagraphBlockStyle.HEADING_2),
                RichBlock.Paragraph(text = "कार्यालयको नाम र ठेगाना", style = ParagraphBlockStyle.BODY),
                RichBlock.Paragraph(
                    text = "विषय: निवेदन सम्बन्धमा।",
                    style = ParagraphBlockStyle.HEADING_2,
                    alignment = RichTextAlign.CENTER,
                    isUnderline = true
                ),
                RichBlock.Paragraph(text = "महोदय,", style = ParagraphBlockStyle.BODY),
                RichBlock.Paragraph(
                    text = "उपरोक्त सम्बन्धमा म निवेदक [तपाईंको नाम], [ठेगाना] निवासीले तपसिल बमोजिमको व्यहोरा अनुरोध गर्दै यो निवेदन पेश गरेको छु। कृपया मेरो निवेदनमाथि उचित कारबाही गरिदिनुहुन सादर अनुरोध गर्दछु।",
                    style = ParagraphBlockStyle.BODY
                ),
                RichBlock.Paragraph(text = "भवदीय,", style = ParagraphBlockStyle.BODY, alignment = RichTextAlign.RIGHT),
                RichBlock.Paragraph(text = "निवेदकको नाम र हस्ताक्षर", style = ParagraphBlockStyle.BODY, alignment = RichTextAlign.RIGHT, isBold = true)
            )
        )

        OfficeTemplateKind.BUSINESS_BUDGET -> RichDocumentModel("Budget", emptyList())
    }

    fun buildBusinessBudgetWorkbook(): WorkbookModel = WorkbookModel(
        sheets = listOf(
            WorksheetModel(
                name = "Monthly Budget",
                rows = listOf(
                    listOf("Category", "Department", "Planned (NPR)", "Actual (NPR)", "Variance", "Status"),
                    listOf("Cloud & AI", "Engineering", "25000", "22500", "=C2-D2", "=IF(E2>=0,\"Under\",\"Over\")"),
                    listOf("Marketing", "Growth", "40000", "43000", "=C3-D3", "=IF(E3>=0,\"Under\",\"Over\")"),
                    listOf("Office Ops", "Admin", "30000", "28000", "=C4-D4", "=IF(E4>=0,\"Under\",\"Over\")"),
                    listOf("Training", "Engineering", "15000", "14000", "=C5-D5", "=IF(E5>=0,\"Under\",\"Over\")"),
                    listOf("Total", "", "=SUM(C2:C5)", "=SUM(D2:D5)", "=SUM(E2:E5)", "=COUNTIF(F2:F5,\"Under\")"),
                    listOf("Engineering Spend", "", "", "=SUMIF(B2:B5,\"Engineering\",D2:D5)", "=AVERAGE(D2:D5)", "")
                )
            )
        )
    )
}
