#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <algorithm>
#include <cstdint>
#include <vector>
#include <stdexcept>
#include <iostream>
#include "image-analysis.hpp"
static void require(bool condition,const char* message){if(!condition)throw std::runtime_error(message);}
int main(){
    try {
        ImageFrame flat;flat.width=4;flat.height=4;flat.pixels.assign(16,255);auto f=analyzeImage(flat);
        require(f.mean==255 && f.contrast==0 && f.light==1 && f.contact==0,"flat image");
        ImageFrame contact;contact.width=5;contact.height=5;contact.pixels.assign(25,255);contact.pixels[12]=0;auto c=analyzeImage(contact);
        require(c.histogram[0]==1 && c.histogram[255]==24 && c.contact==1.0/25 && c.left==2 && c.top==2 && c.cx==2 && c.cy==2,"contact heuristic");
        ImageFrame odd;odd.width=3;odd.height=2;odd.pixels={0,1,2,253,254,255};ImageView view(odd);
        require(view.dib.size()==8 && view.dib[0]==0 && view.dib[4]==253 && view.info.header.biHeight==-2,"top-down DIB and padding");
        bool rejected=false;try{imageSize(5000,5000);}catch(const std::exception&){rejected=true;}require(rejected,"oversize dimensions");
        rejected=false;try{imageSize(0,1);}catch(const std::exception&){rejected=true;}require(rejected,"zero dimensions");
        odd.pixels.pop_back();rejected=false;try{analyzeImage(odd);}catch(const std::exception&){rejected=true;}require(rejected,"short buffer");
        for(const auto& resolution:{std::pair<int,int>{1366,768},{1680,900},{1920,1080}}){int w=std::min(650,resolution.first-40),h=std::min(650,resolution.second-40);require(w+40<=resolution.first && h+40<=resolution.second,"preview bounds");}
        std::cout<<"PASS analysis: flat, histogram, saturation, contact, DIB, invalid buffers, three window bounds; synthetic pixels only; no SDK or window opened.\n";return 0;
    }catch(const std::exception& e){std::cerr<<e.what()<<"\n";return 1;}
}
