import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

public class Main {

    /** 细分轮数：4 → 16 → 64 → 256 → 1024 个三角形 */
    private static final int SUBDIVISIONS = 4;

    public static void main(String[] args) {
        JFrame frame = new JFrame();
        Container pane = frame.getContentPane();
        pane.setLayout(new BorderLayout());

        // 一个四面体：4 个三角形就够描述，中心在原点 (0, 0, 0)
        List<Triangle> tris = new ArrayList<>();
        tris.add(new Triangle(new Vertex(100, 100, 100),
                new Vertex(-100, -100, 100),
                new Vertex(-100, 100, -100),
                Color.WHITE));
        tris.add(new Triangle(new Vertex(100, 100, 100),
                new Vertex(-100, -100, 100),
                new Vertex(100, -100, -100),
                Color.RED));
        tris.add(new Triangle(new Vertex(-100, 100, -100),
                new Vertex(100, -100, -100),
                new Vertex(100, 100, 100),
                Color.GREEN));
        tris.add(new Triangle(new Vertex(-100, 100, -100),
                new Vertex(100, -100, -100),
                new Vertex(-100, -100, 100),
                Color.BLUE));

        // 每一轮把每个三角形一分为四，并把顶点推到球面上
        for (int i = 0; i < SUBDIVISIONS; i++) {
            tris = inflate(tris);
        }
        // 匿名内部类只能捕获 effectively final 的变量
        final List<Triangle> model = tris;

        // slider to control horizontal rotation
        JSlider headingSlider = new JSlider(0, 360, 180);
        pane.add(headingSlider, BorderLayout.SOUTH);

        // slider to control vertical rotation
        JSlider pitchSlider = new JSlider(SwingConstants.VERTICAL, -90, 90, 0);
        pane.add(pitchSlider, BorderLayout.EAST);

        // panel to display render results
        JPanel renderPanel = new JPanel() {
            public void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g;
                g2.setColor(Color.BLACK);
                g2.fillRect(0, 0, getWidth(), getHeight());

                // heading：绕 Y 轴旋转（左右）
                double heading = Math.toRadians(headingSlider.getValue());
                Matrix3 headingTransform = new Matrix3(new double[]{
                        Math.cos(heading), 0, -Math.sin(heading),
                        0, 1, 0,
                        Math.sin(heading), 0, Math.cos(heading)
                });
                // pitch：绕 X 轴旋转（上下）
                double pitch = Math.toRadians(pitchSlider.getValue());
                Matrix3 pitchTransform = new Matrix3(new double[]{
                        1, 0, 0,
                        0, Math.cos(pitch), Math.sin(pitch),
                        0, -Math.sin(pitch), Math.cos(pitch)
                });
                // 预乘成一个矩阵：每个顶点只做一次变换
                Matrix3 transform = headingTransform.multiply(pitchTransform);

                BufferedImage img = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_ARGB);
                // z-buffer：每个像素记录目前见过的最大深度
                double[] zBuffer = new double[img.getWidth() * img.getHeight()];
                for (int q = 0; q < zBuffer.length; q++) {
                    zBuffer[q] = Double.NEGATIVE_INFINITY;
                }

                for (Triangle t : model) {
                    Vertex v1 = transform.transform(t.v1());
                    Vertex v2 = transform.transform(t.v2());
                    Vertex v3 = transform.transform(t.v3());

                    // 法线必须在旋转之后的顶点上求：光照要跟着物体一起转
                    Vertex normal = normal(v1, v2, v3);
                    double shade = Math.abs(normal.z()); // 光线方向 (0,0,1)，所以 cosθ = Nz
                    Color shaded = getShade(t.color(), shade);

                    // 不再用 Graphics2D 平移，手动把原点挪到画布中心
                    v1 = new Vertex(v1.x() + getWidth() / 2.0, v1.y() + getHeight() / 2.0, v1.z());
                    v2 = new Vertex(v2.x() + getWidth() / 2.0, v2.y() + getHeight() / 2.0, v2.z());
                    v3 = new Vertex(v3.x() + getWidth() / 2.0, v3.y() + getHeight() / 2.0, v3.z());

                    // 只遍历三角形包围盒里的像素，省掉画布外的部分
                    int minX = (int) Math.max(0, Math.ceil(Math.min(v1.x(), Math.min(v2.x(), v3.x()))));
                    int maxX = (int) Math.min(img.getWidth() - 1, Math.floor(Math.max(v1.x(), Math.max(v2.x(), v3.x()))));
                    int minY = (int) Math.max(0, Math.ceil(Math.min(v1.y(), Math.min(v2.y(), v3.y()))));
                    int maxY = (int) Math.min(img.getHeight() - 1, Math.floor(Math.max(v1.y(), Math.max(v2.y(), v3.y()))));

                    double triangleArea = (v1.y() - v3.y()) * (v2.x() - v3.x())
                            + (v2.y() - v3.y()) * (v3.x() - v1.x());
                    if (Math.abs(triangleArea) < 1e-6) {
                        continue; // 退化三角形（侧对镜头），跳过
                    }

                    for (int y = minY; y <= maxY; y++) {
                        for (int x = minX; x <= maxX; x++) {
                            // 重心坐标：三个权重都在 [0,1] 内，像素就在三角形里
                            double b1 = ((y - v3.y()) * (v2.x() - v3.x()) + (v2.y() - v3.y()) * (v3.x() - x)) / triangleArea;
                            double b2 = ((y - v1.y()) * (v3.x() - v1.x()) + (v3.y() - v1.y()) * (v1.x() - x)) / triangleArea;
                            double b3 = ((y - v2.y()) * (v1.x() - v2.x()) + (v1.y() - v2.y()) * (v2.x() - x)) / triangleArea;
                            if (b1 >= 0 && b1 <= 1 && b2 >= 0 && b2 <= 1 && b3 >= 0 && b3 <= 1) {
                                // 用重心坐标插值出这个像素的深度
                                double depth = b1 * v1.z() + b2 * v2.z() + b3 * v3.z();
                                int zIndex = y * img.getWidth() + x;
                                if (zBuffer[zIndex] < depth) {
                                    img.setRGB(x, y, shaded.getRGB());
                                    zBuffer[zIndex] = depth;
                                }
                            }
                        }
                    }
                }
                g2.drawImage(img, 0, 0, null);
            }
        };
        pane.add(renderPanel, BorderLayout.CENTER);

        // 拖动滑块时强制重绘
        headingSlider.addChangeListener(e -> renderPanel.repaint());
        pitchSlider.addChangeListener(e -> renderPanel.repaint());

        frame.setSize(400, 400);
        frame.setVisible(true);
    }

    /** 三角形法线：AB × AC，再归一化。 */
    private static Vertex normal(Vertex v1, Vertex v2, Vertex v3) {
        double abx = v2.x() - v1.x();
        double aby = v2.y() - v1.y();
        double abz = v2.z() - v1.z();
        double acx = v3.x() - v1.x();
        double acy = v3.y() - v1.y();
        double acz = v3.z() - v1.z();

        double nx = aby * acz - abz * acy;
        double ny = abz * acx - abx * acz;
        double nz = abx * acy - aby * acx;

        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length == 0) {
            return new Vertex(0, 0, 0);
        }
        return new Vertex(nx / length, ny / length, nz / length);
    }

    /**
     * Java 的 Color 是 sRGB 编码，直接乘 shade 会暗得太快。
     * 先近似转到线性空间，乘完 shade 再转回 sRGB。
     */
    private static Color getShade(Color color, double shade) {
        double redLinear = Math.pow(color.getRed(), 2.4) * shade;
        double greenLinear = Math.pow(color.getGreen(), 2.4) * shade;
        double blueLinear = Math.pow(color.getBlue(), 2.4) * shade;

        int red = (int) Math.pow(redLinear, 1 / 2.4);
        int green = (int) Math.pow(greenLinear, 1 / 2.4);
        int blue = (int) Math.pow(blueLinear, 1 / 2.4);

        return new Color(red, green, blue);
    }

    /** 每个三角形一分为四，并把顶点推到球面上。 */
    private static List<Triangle> inflate(List<Triangle> tris) {
        List<Triangle> result = new ArrayList<>();
        for (Triangle t : tris) {
            Vertex v1 = projectToSphere(t.v1());
            Vertex v2 = projectToSphere(t.v2());
            Vertex v3 = projectToSphere(t.v3());
            Vertex m1 = projectToSphere(midpoint(v1, v2));
            Vertex m2 = projectToSphere(midpoint(v2, v3));
            Vertex m3 = projectToSphere(midpoint(v1, v3));

            result.add(new Triangle(v1, m1, m3, t.color()));
            result.add(new Triangle(v2, m1, m2, t.color()));
            result.add(new Triangle(v3, m2, m3, t.color()));
            result.add(new Triangle(m1, m2, m3, t.color()));
        }
        return result;
    }

    private static Vertex midpoint(Vertex a, Vertex b) {
        return new Vertex(
                (a.x() + b.x()) / 2,
                (a.y() + b.y()) / 2,
                (a.z() + b.z()) / 2
        );
    }

    /** 把顶点沿半径方向推到半径 sqrt(30000) ≈ 173.2 的球面上。 */
    private static Vertex projectToSphere(Vertex v) {
        double length = Math.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z());
        double scale = Math.sqrt(30000) / length;
        return new Vertex(v.x() * scale, v.y() * scale, v.z() * scale);
    }

    public record Vertex(double x, double y, double z) {
    }

    public record Triangle(Vertex v1, Vertex v2, Vertex v3, Color color) {
    }

    /** 用 9 个 double 行优先存储的 3×3 矩阵。 */
    static class Matrix3 {
        private final double[] values;

        Matrix3(double[] values) {
            this.values = values;
        }

        Matrix3 multiply(Matrix3 other) {
            double[] result = new double[9];
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    for (int i = 0; i < 3; i++) {
                        result[row * 3 + col] +=
                                values[row * 3 + i] * other.values[i * 3 + col];
                    }
                }
            }
            return new Matrix3(result);
        }

        /** 行向量 × 矩阵：[x y z] * M */
        Vertex transform(Vertex in) {
            return new Vertex(
                    in.x() * values[0] + in.y() * values[3] + in.z() * values[6],
                    in.x() * values[1] + in.y() * values[4] + in.z() * values[7],
                    in.x() * values[2] + in.y() * values[5] + in.z() * values[8]
            );
        }
    }
}
