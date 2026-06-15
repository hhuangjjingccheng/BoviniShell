#!/bin/bash
# Fetch System Information
# Separated by '---' for Java parsing
# 1. OS Info
# 2. Uptime
# 3. Load Average
# 4. Memory (free -m)
# 5. CPU Stats (/proc/stat)
# 6. Disk Usage (df)
# 7. Top Processes (ps aux)
# 8. Network Traffic (/proc/net/dev)

export LANG=C
export LC_ALL=C

# 1. OS Release
cat /etc/os-release 2>/dev/null | grep PRETTY_NAME | cut -d= -f2 | tr -d '"'
echo '---'

# 2. Uptime
cat /proc/uptime
echo '---'

# 3. Load Avg
cat /proc/loadavg
echo '---'

# 4. Memory
free -m
echo '---'

# 5. CPU
grep 'cpu ' /proc/stat
echo '---'

# 6. Disk (use printf to avoid scientific notation for large numbers)
df -kP / | tail -n 1 | awk '{printf "%.0f %.0f\n", $2*1024, $3*1024}'
echo '---'

# 7. Top 10 processes by memory usage
ps aux --sort=-%mem | awk 'NR<=10 {print $2, $1, $4, $3, $11}' | tail -n +2
echo '---'

# 8. Network traffic statistics
cat /proc/net/dev | awk '{if(NR>2){gsub(/:/," "); $0=$0; rx+=$2; tx+=$10}} END{printf "%.0f\n%.0f\n", rx, tx}'
