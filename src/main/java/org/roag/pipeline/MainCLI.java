package org.roag.pipeline;

import org.roag.ocr.ReceiptOCR;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

public class MainCLI {

    public enum CLIArgument {
        FILE("-file", false),
        REST_ENDPOINT("-restEndpoint", false),
        STORE_NAME("-storeName", false),
        TESSDATA_PATH("-tessdataPath", false),
        DEBUG_IMAGES("-debugImages", true); // flag: dump preprocessed image per stage

        private final String name;
        private final boolean flag;

        CLIArgument(final String name, final boolean flag) {
            this.name = name;
            this.flag = flag;
        }

        public boolean isFlag() {
            return flag;
        }

        @Override
        public String toString() {
            return name;
        }

        public static CLIArgument fromName(String name) {
            for (CLIArgument arg : CLIArgument.values()) {
                if (arg.toString().equals(name)) {
                    return arg;
                }
            }
            throw new IllegalArgumentException("Illegal name of argument: " + name);
        }
    }

    public static void main(String[] args) {

        System.out.println("args = " + Arrays.toString(args));
        Map<CLIArgument, String> arguments = new EnumMap<>(CLIArgument.class);

        for (int i = 0; i < args.length; i++) {
            if (args[i].startsWith("-")) {
                var arg = CLIArgument.fromName(args[i]);
                if (arg.isFlag()) {
                    arguments.put(arg, "true"); // flags take no value
                } else if (i + 1 < args.length) {
                    arguments.put(arg, args[i + 1]);
                    i++; // Skip the next argument since it's a value
                }
            }
        }

        // Print parsed arguments
        if (arguments.isEmpty()) {
            System.out.println("No valid arguments provided.");
            return;
        } else if (!arguments.containsKey(CLIArgument.FILE)) {
            System.out.println("No input file provided. It must be provided as input parameter: \"-file path\"");
            return;
        } else {
            System.out.println("Parsed Arguments:");
            arguments.forEach((key, value) -> System.out.println(key + " = " + value));
        }

        if (!arguments.containsKey(CLIArgument.TESSDATA_PATH)) {
            System.out.println("\nWarning: \nPath to tessData is not provided. The default path will be used: " + ReceiptOCR.DEFAULT_TESSDATA_PATH + " To override the default value use input parameter: \"-tessdataPath path\"\n");
        }

        //Running pipeline
        System.out.println("Running Optical Character Recognition (OCR) and parsing for file: " + arguments.get(CLIArgument.FILE));
        var pipeline = new ReceiptPipeline();
        var ocr = new Object() {
            String value = "";
        };
        var json = new Object() {
            String value = "";
        };
        pipeline
                .withFile(arguments.get(CLIArgument.FILE))
                .withTessdataPath(arguments.get(CLIArgument.TESSDATA_PATH))
                .ocr(o -> ocr.value = o
                        .withStageDump(arguments.containsKey(CLIArgument.DEBUG_IMAGES))
                        .upscale(1000)
                        .grayscale()
                        //.blur()
                        //.adaptiveThreshold() // commented out blur() and adaptiveThreshold() as they are not working well with the OCR engine
                        .deskew()
                        .ocr()
                        .getOcrAsString())
                .parse(parser ->
                        json.value = parser
                                .withText(ocr.value)
                                .withStoreName(arguments.get(CLIArgument.STORE_NAME))
                                .removeNoiseSymbols()
                                .processMultilines()
                                .parseAndConvertToTable()
                                .toJson());

        if (arguments.containsKey(CLIArgument.REST_ENDPOINT)) {
            System.out.println("Sending result of recognition to endpoint: " + arguments.get(CLIArgument.REST_ENDPOINT));
            pipeline
                    .withEndpoint(arguments.get(CLIArgument.REST_ENDPOINT))
                    .send(json.value);
        }
    }
}
