import java.io.*;

class HealthIncident {
    // healt objemizin istenen özellikleri
    final int time;
    final String disease;
    final double lat;
    final double lon;
    final String location;           
    final double infectionRate;
    final int populationAffected;
    final double severity;
    final String agency;             

    // severity-ordered-list içindeki konumu tutsun diye kullanıyoruz O(1) zamanda ulaşmak için
    Position<HealthIncident> severityPos;

    HealthIncident(
        int time, String disease, double lat, double lon, String location,
        double infectionRate, int populationAffected, double severity, String agency
    ) {
        this.time = time;
        this.disease = disease;
        this.lat = lat;
        this.lon = lon;
        this.location = location;
        this.infectionRate = infectionRate;
        this.populationAffected = populationAffected;
        this.severity = severity;
        this.agency = agency;
    }
}

class Watcher {
    final String name;
    final double lat;   
    final double lon;
    Watcher(String name, double lat, double lon) {
        this.name = name;
        this.lat = lat;
        this.lon = lon;
    }
}

public class HealthAlertNotification {

    // kullanmamız gereken veri yapıları
    private final LinkedPositionalList<Watcher> watcherList = new LinkedPositionalList<>();
    private final LinkedQueue<HealthIncident> incidentQueue = new LinkedQueue<>();
    private final LinkedPositionalList<HealthIncident> severityOrderedList = new LinkedPositionalList<>();

    //dosya akışı için
    private BufferedReader watcherReader;
    private BufferedReader healthReader;
    private String nextWatcherLine = null;
    private String nextHealthLine = null;
    private Integer nextWatcherTime = null;
    private Integer nextHealthTime = null;

    private boolean showAll = false;

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("java HealthAlertNotification [--all] <watcherFile> <healthFile>");
            return;
        }

        boolean showAll = false;
        String watcherFile;
        String healthFile;

        if ("--all".equals(args[0])) {
            if (args.length != 3) {
                System.err.println("java HealthAlertNotification [--all] <watcherFile> <healthFile>");
                return;
            }
            showAll = true;
            watcherFile = args[1];
            healthFile  = args[2];
        } else {
            if (args.length != 2) {
                System.err.println("java HealthAlertNotification [--all] <watcherFile> <healthFile>");
                return;
            }
            watcherFile = args[0];
            healthFile  = args[1];
        }

        HealthAlertNotification app = new HealthAlertNotification(showAll);
        app.run(watcherFile, healthFile);
    }

    public HealthAlertNotification(boolean showAll) {
        this.showAll = showAll;
    }

    // === kodumun ana yürütüldüğü kısım ===
    private void run(String watcherFile, String healthFile) throws Exception {
        watcherReader = new BufferedReader(new FileReader(watcherFile));
        healthReader  = new BufferedReader(new FileReader(healthFile));

        // İlk satırları önceden al
        ilerleWatcher();
        ilerleHealth();

        int currentTime = 0;
        // Saat saat ilerle (iki dosya da bitene kadar)
        while (nextWatcherLine != null || nextHealthLine != null) {

            // Bu saate denk gelen tüm user olaylarını önce  işle (öncelik kuralı)
            while (nextWatcherLine != null && nextWatcherTime != null && nextWatcherTime == currentTime) {
                deleteOldIncidents(currentTime); //  hep güncel kalmak için gerekli 
                processWatcherEvent(nextWatcherLine, currentTime);
                ilerleWatcher();
            }

            // Bu saate denk gelen tüm healt olaylarını işle
            while (nextHealthLine != null && nextHealthTime != null && nextHealthTime == currentTime) {
                deleteOldIncidents(currentTime);
                HealthIncident inc = parseHealthIncident(nextHealthLine);
                insertIncident(inc);                    // iki yapıya da ekle
                if (showAll) {
                    // "(Disease: <disease>) at <location> is inserted into incident-queue"
                    System.out.println("(Disease: " + inc.disease + ") at " + inc.location + " is inserted into incident-queue");
                }
                notifyWatchers(inc);                    // yakın watcher'lar
                ilerleHealth();
            }

            // Sonraki saate geç
            currentTime++;
        }
    }

    //  Dosya okumada bir adım ilerletelim 
    private void ilerleWatcher() throws IOException {
        nextWatcherLine = watcherReader.readLine();
        nextWatcherTime = (nextWatcherLine == null) ? null : parseOndekiInt(nextWatcherLine);
    }

    private void ilerleHealth() throws IOException {
        nextHealthLine = healthReader.readLine();
        nextHealthTime = (nextHealthLine == null) ? null : parseOndekiInt(nextHealthLine);
    }

    private int parseOndekiInt(String line) {
        line = line.trim();
        // negatif sayılar da olabilir ama zamanlar negatif değil; burada doğrudan split kullanacağız
        String[] parts = line.split("\\s+");
        return Integer.parseInt(parts[0]);
    }

    // === Watcher event işle ===
    private void processWatcherEvent(String line, int currentTime) {
        String[] toks = line.trim().split("\\s+");

        if (toks.length < 2) return;

        String cmd = toks[1];

        if ("add".equals(cmd)) {
            // dikkat: inputlarda "latitude longitude" yazıyor; örneklerde de aynı, ben de o şekilde iki sayıyı aldım
            double lat = Double.parseDouble(toks[2]);
            double lon = Double.parseDouble(toks[3]);
            String name = toks[4];
            addWatcher(new Watcher(name, lat, lon));
            System.out.println(name + " is added to the watcher-list");
        }
        else if ("delete".equals(cmd)) {
            String name = toks[2];
            deleteWatcherByName(name);
            System.out.println(name + " is removed from the watcher-list");
        }
        else if ("query-highest".equals(cmd)) {
            // Sadece başlığı ve tek kaydı bas (veya "No records")
            if (severityOrderedList.isEmpty()) {
                System.out.println("No records");
            } else {
                Position<HealthIncident> p = severityOrderedList.first();
                HealthIncident top = p.getElement();
                System.out.println("Most severe health incident in past 6 hours:");
                System.out.println("(Disease: " + top.disease + ") Severity: " + formatDouble(top.severity) + " at " + top.location);
            }
        }
        else if ("query-disease".equals(cmd)) {
            String disease = toks[2];
            boolean any = false;
            for (Position<HealthIncident> p = severityOrderedList.first(); p != null; p = severityOrderedList.after(p)) {
                HealthIncident h = p.getElement();
                if (disease.equals(h.disease)) {
                    System.out.println("(Disease: " + h.disease + ") Severity: " + formatDouble(h.severity) + " at " + h.location);
                    any = true;
                }
            }
            if (!any) System.out.println("No records");
        }
        else if ("query-region".equals(cmd)) {
            double lat = Double.parseDouble(toks[2]);
            double lon = Double.parseDouble(toks[3]);
            double radius = Double.parseDouble(toks[4]);
            boolean any = false;
            for (Position<HealthIncident> p = severityOrderedList.first(); p != null; p = severityOrderedList.after(p)) {
                HealthIncident h = p.getElement();
                double d = distance(lat, lon, h.lat, h.lon);
                if (d < radius) {
                    System.out.println("(Disease: " + h.disease + ") Severity: " + formatDouble(h.severity) + " at " + h.location);
                    any = true;
                }
            }
            if (!any) System.out.println("No records");
        }
        // diğer komut yok
    }

    // Watcher-list işlemleri 
    private void addWatcher(Watcher w) {
        watcherList.addLast(w); // kayıt sırasını koru
    }

    private void deleteWatcherByName(String name) {
        for (Position<Watcher> p = watcherList.first(); p != null; p = watcherList.after(p)) {
            if (p.getElement().name.equals(name)) {
                watcherList.remove(p);
                return;
            }
        }
        // yoksa direk geçiyoruz
    }

    // === Health incident eklemediğim ve de veri yapılarını güncellediğim kısım ===
    private void insertIncident(HealthIncident inc) {
        // 1) queue'ya ekle
        incidentQueue.enqueue(inc);

        // 2) severity-ordered-list'e yerinde ekle (azalan şekilde gidiyor)
        if (severityOrderedList.isEmpty()) {
            Position<HealthIncident> pos = severityOrderedList.addFirst(inc);
            inc.severityPos = pos;
        } else {
            Position<HealthIncident> p = severityOrderedList.first();
            boolean inserted = false;
            while (p != null) {
                HealthIncident cur = p.getElement();
                if (inc.severity >= cur.severity) {
                    Position<HealthIncident> pos = severityOrderedList.addBefore(p, inc);
                    inc.severityPos = pos;
                    inserted = true;
                    break;
                }
                p = severityOrderedList.after(p);
            }
            if (!inserted) {
                Position<HealthIncident> pos = severityOrderedList.addLast(inc);
                inc.severityPos = pos;
            }
        }
    }

    // 6 saatlik sınırı koru 
    private void deleteOldIncidents(int currentTime) {
        while (!incidentQueue.isEmpty()) {
            HealthIncident h = incidentQueue.first();
            if (currentTime - h.time > 6) {
                incidentQueue.dequeue();
                // severity-ordered-list’ten O(1) çıkarmak için Position kullandık
                if (h.severityPos != null) {
                    severityOrderedList.remove(h.severityPos);
                    h.severityPos = null;
                }
            } else {
                break;
            }
        }
    }

    // Bildirim (eğer watcher yakınsa) 
    private void notifyWatchers(HealthIncident inc) {
        for (Position<Watcher> p = watcherList.first(); p != null; p = watcherList.after(p)) {
            Watcher w = p.getElement();
            double d = distance(w.lat, w.lon, inc.lat, inc.lon);
            if (d < 2.0 * inc.severity) {
                System.out.println("(Disease: " + inc.disease + ") at " + inc.location + " is close to " + w.name);
            }
        }
    }

    //  Parsers 
    private HealthIncident parseHealthIncident(String line) {
        // <time> <disease> <lat> <lon> <location> <infection_rate> <population_affected> <severity> <agency> olarak ayırmalıyız
        String[] s = line.trim().split("\\s+");
        int time = Integer.parseInt(s[0]);
        String disease = s[1];
        double lat = Double.parseDouble(s[2]);
        double lon = Double.parseDouble(s[3]);
        String location = s[4];
        double infectionRate = Double.parseDouble(s[5]);
        int population = Integer.parseInt(s[6]);
        double severity = Double.parseDouble(s[7]);
        String agency = s[8];
        return new HealthIncident(time, disease, lat, lon, location, infectionRate, population, severity, agency);
    }

    // uzaklık hesaplama
    private static double distance(double lat1, double lon1, double lat2, double lon2) {
        double a = lat1 - lat2;
        double b = lon1 - lon2;
        return Math.sqrt(a*a + b*b);
    }
    private static String formatDouble(double v) {
       //3.0000 gibi sayıları düzgün hale soksun diye koydum
        String s = String.valueOf(v);
        return s;
    }
}