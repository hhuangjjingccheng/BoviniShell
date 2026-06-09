public class TestRegex {
    public static void main(String[] args) {
        String text = "\u001B[3J\u001B[H\u001B[2J";
        boolean shouldPushUp = text.contains("\u001B[2J") || text.contains("\u001B[3J") || text.contains("\u001B[J") || text.contains("\f");
        System.out.println("shouldPushUp: " + shouldPushUp);
        
        String cleanText = text.replaceAll("\u001B\\[[\\d;\\?]*[a-zA-Z]", "");
        System.out.println("cleanText: [" + cleanText + "]");
    }
}
