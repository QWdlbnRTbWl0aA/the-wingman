package com.wingman.sammy.media;

import com.wingman.sammy.dto.SavedMedia;
import org.apache.tika.exception.TikaException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.pages.TextPolicy;
import org.apache.tika.parser.pdf.PDFParser;
import org.apache.tika.parser.pdf.PDFParserConfig;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Component;
import org.xml.sax.SAXException;

import java.io.IOException;
import java.nio.file.Path;

@Component
public class MediaHandlingHelper {
    public void imageAnalyzer(SavedMedia savedMedia) {
    }

    public String pdfParser(SavedMedia savedMedia) {
        Path file = Path.of(savedMedia.path()).resolve(savedMedia.filename());
        PDFParserConfig config = new PDFParserConfig();
        config.pages().setText(TextPolicy.EXTRACT);

        ParseContext context = new ParseContext();
        context.set(PDFParserConfig.class, config);

        BodyContentHandler handler = new BodyContentHandler(-1);
        Metadata metadata = new Metadata();
        PDFParser parser = new PDFParser();

        try (TikaInputStream input = TikaInputStream.get(file)) {
            parser.parse(input, handler, metadata, context);
            String text = handler.toString();
            System.out.println("PDF: " + savedMedia.filename()
                + ", extracted characters: " + text.length()
                + ", blank: " + text.isBlank());
            System.out.println(text);

            if (text.isBlank())
                return useOcr(savedMedia);

            return text;
        } catch (IOException | SAXException| TikaException e){
            throw new RuntimeException("Temporary re-throw " + file, e);
        }
    }

    private String useOcr(SavedMedia savedMedia) {
        return null;
    }
}
