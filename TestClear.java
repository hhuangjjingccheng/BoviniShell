public class TestClear {
    public static void main(String[] args) {
        String output = "\u001B[3J\u001B[H\u001B[2J";
        boolean shouldClear = output.contains("\u001B[2J") || output.contains("\u001B[3J") || output.contains("\u001Bc");
        System.out.println("Should clear: " + shouldClear);
        
        // Let's test with Ubuntu 22 clear command output if possible, wait, I can just run clear in docker?
    }
}
