#include <array>
#include <cmath>
struct ImageFrame {
    uint32_t width=0,height=0;std::vector<unsigned char> pixels;
    ImageFrame()=default;ImageFrame(ImageFrame&&)=default;ImageFrame& operator=(ImageFrame&&)=default;
    ImageFrame(const ImageFrame&)=delete;ImageFrame& operator=(const ImageFrame&)=delete;
    ~ImageFrame(){if(!pixels.empty())SecureZeroMemory(pixels.data(),pixels.size());}
};
static size_t imageSize(uint32_t width,uint32_t height) {
    if(!width || !height || width>4096 || height>4096 || static_cast<uint64_t>(width)*height>16*1024*1024)
        throw std::runtime_error("Dimensões de imagem inválidas ou acima do limite de memória (4096 por eixo, 16 MiB).");
    return static_cast<size_t>(width)*height;
}
struct ImageMetrics {
    std::array<uint64_t,256> histogram{};double mean=0,contrast=0,dark=0,light=0,contact=0,cx=0,cy=0;
    int min=255,max=0,border=0,left=-1,top=-1,right=-1,bottom=-1;
};
static ImageMetrics analyzeImage(const ImageFrame& image) {
    size_t size=imageSize(image.width,image.height);if(image.pixels.size()!=size)throw std::runtime_error("Buffer não corresponde às dimensões.");
    ImageMetrics m;double sum=0,squares=0;std::vector<unsigned char> edge;
    for(uint32_t y=0;y<image.height;y++)for(uint32_t x=0;x<image.width;x++) {
        auto v=image.pixels[static_cast<size_t>(y)*image.width+x];m.histogram[v]++;sum+=v;squares+=v*v;
        m.min=std::min(m.min,static_cast<int>(v));m.max=std::max(m.max,static_cast<int>(v));
        if(x==0 || y==0 || x+1==image.width || y+1==image.height)edge.push_back(v);
    }
    std::nth_element(edge.begin(),edge.begin()+edge.size()/2,edge.end());m.border=edge[edge.size()/2];
    m.mean=sum/size;m.contrast=std::sqrt(std::max(0.0,squares/size-m.mean*m.mean));
    for(int n=0;n<256;n++){if(n<=5)m.dark+=m.histogram[n];if(n>=250)m.light+=m.histogram[n];}
    uint64_t count=0;double sx=0,sy=0;
    for(uint32_t y=0;y<image.height;y++)for(uint32_t x=0;x<image.width;x++)if(std::abs(static_cast<int>(image.pixels[static_cast<size_t>(y)*image.width+x])-m.border)>20) {
        count++;sx+=x;sy+=y;
        if(m.left<0){m.left=m.right=x;m.top=m.bottom=y;}else{m.left=std::min(m.left,static_cast<int>(x));m.right=std::max(m.right,static_cast<int>(x));m.top=std::min(m.top,static_cast<int>(y));m.bottom=std::max(m.bottom,static_cast<int>(y));}
    }
    m.dark/=size;m.light/=size;m.contact=static_cast<double>(count)/size;
    if(count){m.cx=sx/count;m.cy=sy/count;}return m;
}
// GDI viewer: the pixels live only in the calling process; no files, clipboard or shell app.
struct ImageView {
    struct Info {BITMAPINFOHEADER header{};RGBQUAD colors[256]{};} info;
    std::vector<unsigned char> dib;uint32_t width,height;
    explicit ImageView(const ImageFrame& image):width(image.width),height(image.height) {
        size_t stride=(width+3u)&~3u;dib.assign(stride*height,0);
        for(uint32_t y=0;y<height;y++)std::copy_n(image.pixels.data()+static_cast<size_t>(y)*width,width,dib.data()+y*stride);
        info.header.biSize=sizeof(BITMAPINFOHEADER);info.header.biWidth=width;info.header.biHeight=-static_cast<LONG>(height);info.header.biPlanes=1;info.header.biBitCount=8;info.header.biCompression=BI_RGB;
        for(int i=0;i<256;i++)info.colors[i]={static_cast<BYTE>(i),static_cast<BYTE>(i),static_cast<BYTE>(i),0};
    }
    ~ImageView(){if(!dib.empty())SecureZeroMemory(dib.data(),dib.size());}
};
static LRESULT CALLBACK imageWindow(HWND window,UINT message,WPARAM w,LPARAM l) {
    if(message==WM_KEYDOWN && w==VK_ESCAPE){DestroyWindow(window);return 0;}
    if(message==WM_NCCREATE)SetWindowLongPtrW(window,GWLP_USERDATA,reinterpret_cast<LONG_PTR>(reinterpret_cast<CREATESTRUCTW*>(l)->lpCreateParams));
    if(message==WM_PAINT) {
        auto view=reinterpret_cast<ImageView*>(GetWindowLongPtrW(window,GWLP_USERDATA));PAINTSTRUCT paint;HDC dc=BeginPaint(window,&paint);
        if(view){RECT area;GetClientRect(window,&area);double scale=std::min(static_cast<double>(area.right)/view->width,static_cast<double>(area.bottom)/view->height);
            int width=static_cast<int>(view->width*scale),height=static_cast<int>(view->height*scale);
            StretchDIBits(dc,(area.right-width)/2,(area.bottom-height)/2,width,height,0,0,view->width,view->height,view->dib.data(),reinterpret_cast<BITMAPINFO*>(&view->info),DIB_RGB_COLORS,SRCCOPY);}
        EndPaint(window,&paint);return 0;
    }
    return DefWindowProcW(window,message,w,l);
}
static void showImage(const ImageFrame& image) {
    ImageView view(image);HINSTANCE instance=GetModuleHandleW(nullptr);
    WNDCLASSW cls{};cls.lpfnWndProc=imageWindow;cls.hInstance=instance;cls.lpszClassName=L"WadaHouseTemporaryImage";cls.hCursor=LoadCursor(nullptr,IDC_ARROW);
    if(!RegisterClassW(&cls) && GetLastError()!=ERROR_CLASS_ALREADY_EXISTS)throw std::runtime_error("Não foi possível preparar a prévia local.");
    RECT work{};if(!SystemParametersInfoW(SPI_GETWORKAREA,0,&work,0))throw std::runtime_error("Área de trabalho indisponível para prévia.");
    int width=std::min(650,static_cast<int>(work.right-work.left)-40),height=std::min(650,static_cast<int>(work.bottom-work.top)-40);
    HWND window=CreateWindowW(cls.lpszClassName,L"Imagem temporária original — feche para continuar; sem persistência",WS_OVERLAPPEDWINDOW,work.left+20,work.top+20,width,height,nullptr,nullptr,instance,&view);
    if(!window)throw std::runtime_error("Não foi possível exibir a imagem local.");ShowWindow(window,SW_SHOW);
    MSG message;while(IsWindow(window)){int r=GetMessageW(&message,nullptr,0,0);if(r<=0){DestroyWindow(window);break;}TranslateMessage(&message);DispatchMessageW(&message);}
}
